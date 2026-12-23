package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.jsh.erp.datasource.entities.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import java.sql.PreparedStatement;
import java.sql.Statement;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class StoreDepotService {
    private final JdbcTemplate jdbc;
    private final UserService users;
    private final DepotService depots;

    public StoreDepotService(JdbcTemplate jdbc, UserService users, DepotService depots) {
        this.jdbc = jdbc;
        this.users = users;
        this.depots = depots;
    }

    public static class Binding {
        public Long storeId;
        public Long regionId;
        public String code;
        public String name;
        public List<Long> depotIds;
    }

    // JDBC does not run through TenantConfig. Always scope queries by the authenticated tenant.
    private User operator(boolean adminOnly) throws Exception {
        User user = users.getCurrentUser();
        if (user == null || user.getId() == null || user.getTenantId() == null || user.getTenantId() <= 0
                || (adminOnly && !user.getId().equals(user.getTenantId()))) {
            throw new SecurityException("没有门店管理权限");
        }
        return user;
    }

    private Set<Long> allowedIds() throws Exception {
        JSONArray visible = depots.findDepotByCurrentUser();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < visible.size(); i++) {
            ids.add(visible.getJSONObject(i).getLong("id"));
        }
        return ids;
    }

    public Map<String,Object> options() throws Exception {
        User user = operator(false);
        boolean owner = user.getId().equals(user.getTenantId());
        List<Map<String,Object>> stores = jdbc.queryForList(
                "select s.id,s.code,s.name,l.region_id as regionId from jsh_store s " +
                "left join jsh_store_region_link l on l.tenant_id=s.tenant_id and l.store_id=s.id " +
                "where s.tenant_id=? and s.enabled=true order by s.code",
                user.getTenantId());
        List<Map<String,Object>> rows = jdbc.queryForList(
                "select d.id, d.name as depotName, b.store_id as storeId, " +
                "case when h.depot_id is not null then 'HQ_PHYSICAL' when b.store_id is not null " +
                "then 'STORE_PHYSICAL' else 'UNASSIGNED' end as purpose from jsh_depot d " +
                "left join jsh_hq_depot h on h.tenant_id=d.tenant_id and h.depot_id=d.id " +
                "left join jsh_store_depot b on b.tenant_id=d.tenant_id and b.depot_id=d.id " +
                "where d.tenant_id=? and d.enabled=true and d.type=0 and d.delete_flag='0' order by d.id",
                user.getTenantId());
        Set<Long> allowed = allowedIds();
        Set<Long> active = new HashSet<>();
        Set<Long> visible = new HashSet<>();
        for (Map<String,Object> store : stores) active.add((Long) store.get("id"));
        rows.removeIf(row -> !allowed.contains(row.get("id")) ||
                (row.get("storeId") != null && !active.contains(row.get("storeId"))) ||
                (!owner && "UNASSIGNED".equals(row.get("purpose"))));
        for (Map<String,Object> row : rows) visible.add((Long) row.get("storeId"));
        if (!owner) stores.removeIf(store -> !visible.contains(store.get("id")));
        Map<String,Object> result = new HashMap<>();
        List<Map<String,Object>> regions = jdbc.queryForList(
                "select id,code,name from jsh_store_region where tenant_id=? order by code", user.getTenantId());
        if (!owner) {
            Set<Object> regionIds = new HashSet<>();
            for (Map<String,Object> store : stores) regionIds.add(store.get("regionId"));
            regions.removeIf(region -> !regionIds.contains(region.get("id")));
        }
        if (owner) {
            result.put("accounting", jdbc.queryForList(
                    "select d.id,d.name from jsh_hq_depot h join jsh_depot d " +
                    "on d.tenant_id=h.tenant_id and d.id=h.depot_id where h.tenant_id=? and h.accounting_slot=1",
                    user.getTenantId()));
        }
        result.put("regions", regions);
        result.put("stores", stores);
        result.put("depots", rows);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long bind(Binding input) throws Exception {
        User user = operator(true);
        Long tenant = user.getTenantId();
        List<Long> locked = lockUnassigned(user, input);
        Long storeId = input.storeId;
        if (storeId == null) {
            validateProfile(input);
            jdbc.update("insert into jsh_store (tenant_id, code, name, created_by) values (?,?,?,?)",
                    tenant, input.code, input.name, user.getId());
            storeId = jdbc.queryForObject("select id from jsh_store where tenant_id=? and code=?",
                    Long.class, tenant, input.code);
            if (input.regionId != null) setRegion(user, storeId, input.regionId);
        } else {
            lockStore(tenant, storeId);
        }
        for (Long depotId : locked) {
            jdbc.update("insert into jsh_store_depot (tenant_id, store_id, depot_id, bound_by) values (?,?,?,?)",
                    tenant, storeId, depotId, user.getId());
        }
        return storeId;
    }

    private void validateProfile(Binding input) {
        input.code = input.code == null ? "" : input.code.trim();
        input.name = input.name == null ? "" : input.name.trim();
        if (input.code.isEmpty() || input.code.length() > 32 || input.name.isEmpty() || input.name.length() > 64) {
            throw new IllegalArgumentException("编码或名称无效");
        }
    }

    private List<Long> lockUnassigned(User user, Binding input) throws Exception {
        Long tenant = user.getTenantId();
        if (input == null || input.depotIds == null || input.depotIds.isEmpty()
                || input.depotIds.contains(null) || new HashSet<>(input.depotIds).size() != input.depotIds.size()) {
            throw new IllegalArgumentException("请选择不重复的仓库");
        }
        if (!allowedIds().containsAll(input.depotIds)) throw new SecurityException("存在未授权仓库");
        MapSqlParameterSource params = new MapSqlParameterSource("tenant", tenant).addValue("ids", input.depotIds);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        List<Long> locked = named.queryForList(
                "select id from jsh_depot where tenant_id=:tenant and enabled=true and type=0 " +
                "and delete_flag='0' and id in (:ids) order by id for update", params, Long.class);
        if (locked.size() != input.depotIds.size()) throw new IllegalArgumentException("仓库不可用，请刷新后重试");

        // Current reads after locking the same depot rows serialize store and HQ claims.
        String condition = " where tenant_id=:tenant and depot_id in (:ids) for update";
        if (!named.queryForList("select depot_id from jsh_store_depot" + condition, params, Long.class).isEmpty()
                || !named.queryForList("select depot_id from jsh_hq_depot" + condition, params, Long.class).isEmpty()) {
            throw new org.springframework.dao.DuplicateKeyException("仓库已有归属");
        }
        return locked;
    }

    private void lockStore(Long tenant, Long storeId) {
        if (jdbc.queryForList("select id from jsh_store where tenant_id=? and id=? and enabled=true for update",
                Long.class, tenant, storeId).isEmpty()) {
            throw new IllegalArgumentException("门店不可用，请刷新后重试");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void createRegion(Binding input) throws Exception {
        User user = operator(true);
        validateProfile(input);
        jdbc.update("insert into jsh_store_region (tenant_id,code,name,created_by) values (?,?,?,?)",
                user.getTenantId(), input.code, input.name, user.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void moveStore(Binding input) throws Exception {
        User user = operator(true);
        lockStore(user.getTenantId(), input.storeId);
        setRegion(user, input.storeId, input.regionId);
    }

    private void setRegion(User user, Long storeId, Long regionId) {
        Long tenant = user.getTenantId();
        if (regionId != null && jdbc.queryForList(
                "select id from jsh_store_region where tenant_id=? and id=? for update",
                Long.class, tenant, regionId).isEmpty()) {
            throw new IllegalArgumentException("区域不可用");
        }
        jdbc.update("insert into jsh_store_region_link (tenant_id,store_id,region_id,updated_by) values (?,?,?,?) " +
                "on duplicate key update region_id=?, updated_by=?, updated_at=current_timestamp",
                tenant, storeId, regionId, user.getId(), regionId, user.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void bindHeadOffice(Binding input) throws Exception {
        User user = operator(true);
        for (Long id : lockUnassigned(user, input)) {
            jdbc.update("insert into jsh_hq_depot (tenant_id,depot_id,bound_by) values (?,?,?)",
                    user.getTenantId(), id, user.getId());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void createAccounting(Binding input) throws Exception {
        User user = operator(true);
        String name = input.name == null ? "" : input.name.trim();
        if (name.isEmpty() || name.length() > 20) throw new IllegalArgumentException("总仓名称无效");
        if (!jdbc.queryForList("select id from jsh_depot where tenant_id=? and name=? and delete_flag='0'",
                Long.class, user.getTenantId(), name).isEmpty()) {
            throw new org.springframework.dao.DuplicateKeyException("仓库名称重复");
        }
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement stmt = connection.prepareStatement(
                    "insert into jsh_depot (tenant_id,name,type,enabled,is_default,delete_flag) values (?,?,?,true,false,'0')",
                    Statement.RETURN_GENERATED_KEYS);
            stmt.setLong(1, user.getTenantId());
            stmt.setString(2, name);
            stmt.setInt(3, DepotService.ACCOUNTING_TYPE);
            return stmt;
        }, key);
        jdbc.update("insert into jsh_hq_depot (tenant_id,depot_id,accounting_slot,bound_by) values (?,?,1,?)",
                user.getTenantId(), key.getKey().longValue(), user.getId());
    }
}

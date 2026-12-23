package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.jsh.erp.datasource.entities.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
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
                "select id, code, name from jsh_store where tenant_id=? and enabled=true order by code",
                user.getTenantId());
        List<Map<String,Object>> rows = jdbc.queryForList(
                "select d.id, d.name as depotName, b.store_id as storeId from jsh_depot d " +
                "left join jsh_store_depot b on b.tenant_id=d.tenant_id and b.depot_id=d.id " +
                "where d.tenant_id=? and d.enabled=true and d.type=0 and d.delete_flag='0' order by d.id",
                user.getTenantId());
        Set<Long> allowed = allowedIds();
        Set<Long> active = new HashSet<>();
        Set<Long> visible = new HashSet<>();
        for (Map<String,Object> store : stores) active.add((Long) store.get("id"));
        rows.removeIf(row -> !allowed.contains(row.get("id")) ||
                ((!owner || row.get("storeId") != null) && !active.contains(row.get("storeId"))));
        for (Map<String,Object> row : rows) visible.add((Long) row.get("storeId"));
        if (!owner) stores.removeIf(store -> !visible.contains(store.get("id")));
        Map<String,Object> result = new HashMap<>();
        result.put("stores", stores);
        result.put("depots", rows);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long bind(Binding input) throws Exception {
        User user = operator(true);
        Long tenant = user.getTenantId();
        if (input == null || input.depotIds == null || input.depotIds.isEmpty()
                || input.depotIds.contains(null) || new HashSet<>(input.depotIds).size() != input.depotIds.size()) {
            throw new IllegalArgumentException("请选择不重复的仓库");
        }
        if (!allowedIds().containsAll(input.depotIds)) throw new SecurityException("存在未授权仓库");
        MapSqlParameterSource params = new MapSqlParameterSource("tenant", tenant).addValue("ids", input.depotIds);
        List<Long> locked = new NamedParameterJdbcTemplate(jdbc).queryForList(
                "select id from jsh_depot where tenant_id=:tenant and enabled=true and type=0 " +
                "and delete_flag='0' and id in (:ids) order by id for update", params, Long.class);
        if (locked.size() != input.depotIds.size()) throw new IllegalArgumentException("仓库不可用，请刷新后重试");

        Long storeId = input.storeId;
        if (storeId == null) {
            String code = input.code == null ? "" : input.code.trim();
            String name = input.name == null ? "" : input.name.trim();
            if (code.isEmpty() || code.length() > 32 || name.isEmpty() || name.length() > 64) {
                throw new IllegalArgumentException("请填写门店编码（最多32字符）和名称（最多64字符）");
            }
            jdbc.update("insert into jsh_store (tenant_id, code, name, created_by) values (?,?,?,?)",
                    tenant, code, name, user.getId());
            storeId = jdbc.queryForObject("select id from jsh_store where tenant_id=? and code=?",
                    Long.class, tenant, code);
        } else if (jdbc.queryForList("select id from jsh_store where tenant_id=? and id=? and enabled=true for update",
                Long.class, tenant, storeId).isEmpty()) {
            throw new IllegalArgumentException("门店不可用，请刷新后重试");
        }
        for (Long depotId : locked) {
            jdbc.update("insert into jsh_store_depot (tenant_id, store_id, depot_id, bound_by) values (?,?,?,?)",
                    tenant, storeId, depotId, user.getId());
        }
        return storeId;
    }
}

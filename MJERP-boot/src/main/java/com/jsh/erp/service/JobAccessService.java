package com.jsh.erp.service;

import com.alibaba.fastjson.JSON;
import com.jsh.erp.datasource.entities.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static com.jsh.erp.service.JobAccess.require;

@Service
public class JobAccessService {
    private final JdbcTemplate db;
    private final UserService users;
    private static final List<String> ACTIONS = Arrays.asList("VIEW","WRITE","APPROVE","PAY","EXPORT","FINANCE","ADMIN");

    public JobAccessService(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    public static class Assignment {
        public Long id;
        public String name;
        public String kind;
        public Long scopeId;
        public String scopeName;
        public String creators;
        public List<String> rights;
        public List<Long> destinations;
    }
    public static class Policy {
        public Long userId;
        public Long revision;
        public List<Assignment> jobs;
    }

    private long owner(Long target, boolean lock) throws Exception {
        User u = users.getCurrentUser();
        require(u != null && u.getTenantId() != null && u.getTenantId() > 0 &&
                u.getTenantId().equals(u.getId()) && target != null && !target.equals(u.getId()));
        require(!db.queryForList("select id from jsh_user where tenant_id=? and id=? and delete_flag='0'" +
                (lock ? " for update" : ""), Long.class, u.getId(), target).isEmpty());
        return u.getId();
    }

    private long revision(long tenant, long user) {
        List<Long> rows = db.queryForList("select revision from jsh_job_policy where tenant_id=? and user_id=?",
                Long.class, tenant, user);
        return rows.isEmpty() ? 0 : rows.get(0);
    }

    private List<Assignment> jobs(long tenant, long user) {
        return db.query("select * from jsh_job_assignment where tenant_id=? and user_id=? order by id",
                (rs, row) -> {
                    Assignment a = new Assignment();
                    a.id = rs.getLong("id");
                    a.name = rs.getString("job_name");
                    a.kind = rs.getString("scope_kind");
                    a.scopeId = rs.getLong("scope_id");
                    a.creators = rs.getString("creator_scope");
                    a.rights = Arrays.asList(rs.getString("rights_csv").split(","));
                    a.destinations = JSON.parseArray(rs.getString("destination_ids"), Long.class);
                    return a;
                }, tenant, user);
    }

    @Transactional(readOnly = true)
    public Policy policy(Long target) throws Exception {
        long tenant = owner(target, false);
        Policy result = new Policy();
        result.userId = target;
        result.revision = revision(tenant, target);
        result.jobs = jobs(tenant, target);
        return result;
    }

    private static final String PHYSICAL =
            "d.type=0 and d.enabled=true and d.delete_flag='0' and d.tenant_id=?";
    private static final String DEPOTS =
            " from jsh_depot d left join jsh_store_depot b on b.tenant_id=d.tenant_id and b.depot_id=d.id " +
            "left join jsh_store s on s.tenant_id=b.tenant_id and s.id=b.store_id " +
            "left join jsh_store_region_link r on r.tenant_id=s.tenant_id and r.store_id=s.id " +
            "where " + PHYSICAL + " and (b.store_id is null or s.enabled=true)";

    private void validate(long tenant, Assignment a) {
        require(a != null && a.name != null && !a.name.trim().isEmpty() && a.name.length() <= 64);
        a.name = a.name.trim();
        require(a.rights != null && a.rights.contains("VIEW") && ACTIONS.containsAll(a.rights));
        a.rights = new ArrayList<>(new LinkedHashSet<>(a.rights));
        require(!"审计人员".equals(a.name) || Arrays.asList("VIEW","EXPORT","FINANCE").containsAll(a.rights));
        require(Arrays.asList("ALL","SELF","DEPARTMENT").contains(a.creators));
        require(a.scopeId != null);
        switch (a.kind == null ? "" : a.kind) {
            case "ALL": require(a.scopeId == 0); break;
            case "REGION": require(!db.queryForList("select id from jsh_store_region where tenant_id=? and id=?",
                    Long.class, tenant, a.scopeId).isEmpty()); break;
            case "STORE": require(!db.queryForList("select id from jsh_store where tenant_id=? and id=? and enabled=true",
                    Long.class, tenant, a.scopeId).isEmpty()); break;
            case "DEPOT": require(!db.queryForList("select d.id" + DEPOTS + " and d.id=?",
                    Long.class, tenant, a.scopeId).isEmpty()); break;
            default: require(false);
        }
        boolean company = "ALL".equals(a.kind) && "ALL".equals(a.creators);
        require(company || Collections.disjoint(a.rights, Arrays.asList("ADMIN","FINANCE","PAY")));
        require(!a.rights.contains("PAY") || a.rights.contains("FINANCE"));
        if (a.destinations == null) a.destinations = Collections.emptyList();
        require(a.destinations.size() <= 100);
        if (!a.destinations.isEmpty()) {
            require(a.rights.contains("WRITE") || a.rights.contains("APPROVE"));
            require(db.queryForList("select d.id" + DEPOTS + " and b.store_id is not null", Long.class, tenant)
                    .containsAll(a.destinations));
        }
        a.id = null;
    }

    @Transactional(rollbackFor = Exception.class)
    public long save(Policy policy) throws Exception {
        long tenant = owner(policy.userId, true);
        require(policy.jobs != null && policy.jobs.size() <= 100);
        long previous = revision(tenant, policy.userId);
        if (!Long.valueOf(previous).equals(policy.revision)) {
            throw new IllegalArgumentException("授权已变化，请重新打开后再保存");
        }
        for (Assignment a : policy.jobs) validate(tenant, a);
        long next = previous + 1;
        if (previous == 0) {
            db.update("insert into jsh_job_policy(tenant_id,user_id,revision,updated_by) values(?,?,?,?)",
                    tenant, policy.userId, next, tenant);
        } else {
            db.update("update jsh_job_policy set revision=?,updated_by=?,updated_at=current_timestamp where tenant_id=? and user_id=?",
                    next, tenant, tenant, policy.userId);
            db.update("delete from jsh_job_assignment where tenant_id=? and user_id=?", tenant, policy.userId);
        }
        for (Assignment a : policy.jobs) {
            db.update("insert into jsh_job_assignment(tenant_id,user_id,job_name,scope_kind,scope_id,creator_scope,rights_csv,destination_ids) " +
                    "values(?,?,?,?,?,?,?,?)", tenant, policy.userId, a.name, a.kind, a.scopeId, a.creators,
                    String.join(",", a.rights), JSON.toJSONString(a.destinations));
        }
        db.update("insert into jsh_job_history(tenant_id,user_id,revision,operator_id,assignments) values(?,?,?,?,?)",
                tenant, policy.userId, next, tenant, JSON.toJSONString(policy.jobs));
        return next;
    }

    @Transactional(readOnly = true)
    public Policy mine() throws Exception {
        User u = users.getCurrentUser();
        Policy result = new Policy();
        result.userId = u.getId();
        result.revision = 0L;
        result.jobs = Collections.emptyList();
        if (u.getTenantId() == null || u.getTenantId().equals(u.getId())) return result;
        result.revision = revision(u.getTenantId(), u.getId());
        List<Assignment> list = jobs(u.getTenantId(), u.getId());
        for (Assignment a : list) {
            String table = "REGION".equals(a.kind) ? "jsh_store_region" : "STORE".equals(a.kind) ? "jsh_store" : "jsh_depot";
            a.scopeName = "ALL".equals(a.kind) ? "本企业" :
                    db.queryForList("select name from " + table + " where tenant_id=? and id=?", String.class,
                            u.getTenantId(), a.scopeId).stream().findFirst().orElse("范围已失效");
        }
        result.jobs = list;
        return result;
    }

    public Map<String,Object> choices() throws Exception {
        User u = users.getCurrentUser();
        require(u != null && u.getId() != null && u.getId().equals(u.getTenantId()));
        Map<String,Object> result = new HashMap<>();
        result.put("regions", db.queryForList("select id,concat(code,' · ',name) as name from jsh_store_region where tenant_id=? order by code", u.getId()));
        result.put("stores", db.queryForList("select id,concat(code,' · ',name) as name from jsh_store where tenant_id=? and enabled=true order by code", u.getId()));
        result.put("depots", db.queryForList("select d.id,d.name,b.store_id as storeId" + DEPOTS + " order by d.id", u.getId()));
        return result;
    }

    public JobAccess resolve(User u, String requested) {
        if (u.getTenantId() == null || u.getTenantId().equals(u.getId())) return null;
        require(u.getStatus() != null && u.getStatus() == 0 && !"1".equals(u.getDeleteFlag()));
        long tenant = u.getTenantId(), user = u.getId();
        if (revision(tenant, user) == 0) return null;
        List<Assignment> assignments = jobs(tenant, user);
        require(!assignments.isEmpty());
        Assignment a = assignments.get(0);
        if (requested != null && !requested.isEmpty()) {
            a = assignments.stream().filter(job -> job.id.toString().equals(requested)).findFirst().orElse(null);
            require(a != null);
        }
        JobAccess scope = new JobAccess(tenant, user);
        scope.rights.addAll(a.rights);
        scope.enterprise = "ALL".equals(a.kind);
        String select = "select d.id" + DEPOTS;
        if (scope.enterprise) scope.depots.addAll(db.queryForList(select, Long.class, tenant));
        else {
            String field;
            switch (a.kind) {
                case "REGION": field = "r.region_id"; break;
                case "STORE": field = "s.id"; break;
                case "DEPOT": field = "d.id"; break;
                default: throw new IllegalArgumentException("未知岗位范围");
            }
            scope.depots.addAll(db.queryForList(select + " and " + field + "=?", Long.class, tenant, a.scopeId));
        }
        if (!a.destinations.isEmpty()) {
            scope.destinations.addAll(db.queryForList(select + " and b.store_id is not null", Long.class, tenant));
            scope.destinations.retainAll(a.destinations);
        }
        scope.restrictCreators = !"ALL".equals(a.creators);
        if (scope.restrictCreators) {
            scope.creators.add(user);
            if ("DEPARTMENT".equals(a.creators)) {
                scope.creators.addAll(db.queryForList("select distinct b.user_id from jsh_orga_user_rel a " +
                        "join jsh_orga_user_rel b on a.tenant_id=b.tenant_id and a.orga_id=b.orga_id " +
                        "where a.tenant_id=? and a.user_id=? and a.delete_flag='0' and b.delete_flag='0'",
                        Long.class, tenant, user));
            }
        }
        return scope;
    }

    public List<Map<String,Object>> destinationOptions() {
        JobAccess scope = JobAccess.current();
        if (scope == null || scope.destinations.isEmpty()) return Collections.emptyList();
        return db.queryForList("select d.id,d.name as depotName" + DEPOTS, scope.tenant).stream()
                .filter(d -> scope.destinations.contains(d.get("id")) && !scope.depots.contains(d.get("id")))
                .collect(Collectors.toList());
    }
}

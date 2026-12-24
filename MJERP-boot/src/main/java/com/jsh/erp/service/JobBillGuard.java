package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

import static com.jsh.erp.service.JobAccess.require;

@Service
public class JobBillGuard {
    private final JdbcTemplate db;

    public JobBillGuard(JdbcTemplate db) {
        this.db = db;
    }

    public void byNumber(JobAccess scope, String number) {
        require(number != null && !number.trim().isEmpty());
        List<Long> ids = db.queryForList("select id from jsh_depot_head where tenant_id=? and number=? " +
                "and ifnull(delete_flag,'0')<>'1'", Long.class, scope.tenant, number);
        require(!ids.isEmpty());
        for (Long id : ids) byId(scope, id, false);
    }

    public void byId(JobAccess scope, Long id, boolean approve) {
        require(id != null);
        List<Map<String,Object>> lines = db.queryForList(
                "select h.creator,h.type,h.sub_type,h.source_header_id,i.depot_id,i.receive_depot_id,i.another_depot_id from jsh_depot_head h " +
                "left join jsh_depot_item i on h.id=i.header_id and h.tenant_id=i.tenant_id and ifnull(i.delete_flag,'0')<>'1' " +
                "where h.id=? and h.tenant_id=? and ifnull(h.delete_flag,'0')<>'1'", id, scope.tenant);
        require(!lines.isEmpty());
        for (Map<String,Object> line : lines) {
            Long creator = (Long)line.get("creator");
            Long origin = (Long)line.get("depot_id");
            if ("入库".equals(line.get("type")) && "采购".equals(line.get("sub_type"))
                    && line.get("receive_depot_id") != null) {
                origin = (Long)line.get("receive_depot_id");
            } else if ("出库".equals(line.get("type")) && "调拨".equals(line.get("sub_type"))
                    && line.get("source_header_id") != null && line.get("another_depot_id") != null) {
                origin = (Long)line.get("another_depot_id");
            }
            require(scope.canReadOrigin(origin, creator));
            if (approve) scope.requireApprover(creator);
            Long target = (Long)line.get("another_depot_id");
            if (target != null) require(scope.canReceive(target));
        }
    }

    public void item(JobAccess scope, Long id) {
        List<Long> ids = db.queryForList("select header_id from jsh_depot_item where tenant_id=? and id=?",
                Long.class, scope.tenant, id);
        require(ids.size() == 1);
        byId(scope, ids.get(0), false);
    }

    public void checkIds(String ids, boolean approve) {
        JobAccess scope = JobAccess.current();
        if (scope == null) return;
        require(ids != null && !ids.trim().isEmpty());
        for (String id : ids.split(",")) byId(scope, Long.valueOf(id.trim()), approve);
    }

    public void edit(String info, String rows, boolean update) {
        JobAccess scope = JobAccess.current();
        if (scope == null) return;
        require(scope.rights.contains("WRITE"));
        JSONObject head = JSONObject.parseObject(info);
        if (update) byId(scope, head.getLong("id"), false);
        else require(head.getLong("id") == null);
        require(head.getLong("tenantId") == null || head.getLong("tenantId") == scope.tenant);
        String status = head.getString("status");
        require(status == null || status.isEmpty() || "0".equals(status));
        for (String field : Arrays.asList("linkNumber", "linkApply")) {
            String source = head.getString(field);
            if (source != null && !source.trim().isEmpty()) {
                for (String number : source.split(",")) byNumber(scope, number.trim());
            }
        }
        JSONArray items = JSONArray.parseArray(rows);
        require(items != null && !items.isEmpty());
        for (int i=0; i<items.size(); i++) {
            JSONObject line = items.getJSONObject(i);
            Long origin = line.getLong("depotId");
            if (line.getLong("receiveDepotId") != null) origin = line.getLong("receiveDepotId");
            require(scope.canReadOrigin(origin, scope.user));
            Long target = line.getLong("anotherDepotId");
            if (target != null) require(scope.canReceive(target));
        }
    }
}

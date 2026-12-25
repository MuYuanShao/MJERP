package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.exception.BusinessRunTimeException;
import org.junit.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.*;

import static org.junit.Assert.*;

public class StorePurchaseServiceTest {
    private JdbcTemplate db;
    private User user;
    private Set<Long> allowed;
    private StorePurchaseService service;

    @Before public void setup() {
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        db = new JdbcTemplate(ds);
        db.execute("create table jsh_depot(id bigint primary key,tenant_id bigint,name varchar(50),type int,enabled boolean,delete_flag char,is_default boolean)");
        db.execute("create table jsh_hq_depot(tenant_id bigint,depot_id bigint,accounting_slot tinyint)");
        db.execute("create table jsh_store(id bigint primary key,tenant_id bigint,code varchar(20),name varchar(50),enabled boolean)");
        db.execute("create table jsh_store_depot(tenant_id bigint,depot_id bigint,store_id bigint)");
        db.execute("create table jsh_depot_head(id bigint,tenant_id bigint,number varchar(50),type varchar(20),sub_type varchar(20),status varchar(1),store_receipt_flag char,source_header_id bigint,delete_flag char)");
        db.execute("create table jsh_depot_item(id bigint,tenant_id bigint,header_id bigint,depot_id bigint,receive_depot_id bigint,another_depot_id bigint,delete_flag char)");
        db.execute("create table jsh_store_purchase_transfer(id bigint,tenant_id bigint,source_header_id bigint)");
        db.execute("insert into jsh_depot values(900,63,'HQ',90,true,'0',false),(901,63,'A仓',0,true,'0',true),(902,63,'B仓',0,true,'0',false),(903,63,'停用仓',0,false,'0',false)");
        db.execute("insert into jsh_hq_depot values(63,900,1)");
        db.execute("insert into jsh_store values(901,63,'A','A店',true),(902,63,'B','B店',true),(903,63,'C','C店',true)");
        db.execute("insert into jsh_store_depot values(63,901,901),(63,902,902),(63,903,903)");
        db.execute("insert into jsh_depot_head values(1,63,'CG001','入库','采购','0','1',null,'0'),(2,63,'AUTOZZ1','出库','调拨','1','0',1,'0')");
        user = new User();
        user.setId(99001L);
        user.setTenantId(63L);
        allowed = new LinkedHashSet<>(Arrays.asList(901L, 902L));
        UserService users = new UserService() {
            @Override public User getCurrentUser() { return user; }
        };
        DepotService depots = new DepotService() {
            @Override public JSONArray findDepotByCurrentUser() {
                JSONArray arr = new JSONArray();
                for (Long id : allowed) {
                    JSONObject item = new JSONObject();
                    item.put("id", id);
                    arr.add(item);
                }
                return arr;
            }
        };
        SystemConfigService config = new SystemConfigService() {
            @Override public boolean getStorePurchaseFlag() { return true; }
            @Override public boolean getForceApprovalFlag() { return false; }
        };
        service = new StorePurchaseService(db, users, depots, config);
    }

    @Test public void locksAccountingDepotAndKeepsChosenReceivingDepot() throws Exception {
        String rows = "[{\"depotId\":901,\"barCode\":\"TEST901\",\"unit\":\"件\",\"operNumber\":10,\"unitPrice\":5,\"allPrice\":50}]";
        JSONArray result = JSONArray.parseArray(service.prepareRows(user, rows));
        assertEquals(900L, result.getJSONObject(0).getLongValue("depotId"));
        assertEquals(901L, result.getJSONObject(0).getLongValue("receiveDepotId"));
        assertTrue(service.isStoreReceiptHeader(1L));
        assertFalse(service.isStoreReceiptHeader(2L));
        assertFalse(service.isAutoTransferHeader(1L));
        assertTrue(service.isAutoTransferHeader(2L));
    }

    @Test public void rejectsUnauthorizedReceivingDepotAndDisabledDepot() throws Exception {
        allowed = new LinkedHashSet<>(Collections.singletonList(901L));
        String rows = "[{\"depotId\":902,\"barCode\":\"TEST\",\"unit\":\"件\"}]";
        try { service.prepareRows(user, rows); fail(); }
        catch (BusinessRunTimeException e) { assertEquals(403, e.getCode()); assertTrue(e.getMessage().contains("越权")); }
        String disabled = "[{\"depotId\":903,\"barCode\":\"TEST\",\"unit\":\"件\"}]";
        try { service.prepareRows(user, disabled); fail(); }
        catch (BusinessRunTimeException e) { assertEquals(400, e.getCode()); }
    }

    @Test public void rejectsMissingOrDisabledAccountingDepot() throws Exception {
        String rows = "[{\"depotId\":901,\"barCode\":\"TEST\",\"unit\":\"件\"}]";
        db.update("update jsh_depot set enabled=false where id=900");
        try { service.prepareRows(user, rows); fail(); }
        catch (BusinessRunTimeException e) { assertEquals(400, e.getCode()); assertTrue(e.getMessage().contains("核算总仓")); }
        db.update("delete from jsh_hq_depot");
        try { service.prepareRows(user, rows); fail(); }
        catch (BusinessRunTimeException e) { assertEquals(400, e.getCode()); assertTrue(e.getMessage().contains("未配置核算总仓")); }
    }

    @Test public void onlyHeadquartersOperatorCanReceiveIntoAccountingDepot() throws Exception {
        String rows = "[{\"depotId\":900,\"barCode\":\"TEST\",\"unit\":\"件\"}]";
        try { service.prepareRows(user, rows); fail(); }
        catch (BusinessRunTimeException e) { assertEquals(403, e.getCode()); }
        user.setId(63L);
        JSONArray result = JSONArray.parseArray(service.prepareRows(user, rows));
        assertEquals(900L, result.getJSONObject(0).getLongValue("receiveDepotId"));
        assertEquals(900L, result.getJSONObject(0).getLongValue("depotId"));
    }

    @Test public void optionsShowLockedHqAndAuthorizedDefaultReceivingDepot() throws Exception {
        Map<String, Object> options = service.options();
        assertEquals(Boolean.TRUE, options.get("active"));
        Map<String, Object> hq = (Map<String, Object>) options.get("accountingDepot");
        assertEquals(900L, ((Number) hq.get("id")).longValue());
        assertEquals(901L, ((Number) options.get("defaultReceiveDepotId")).longValue());
        assertEquals(2, ((List<?>) options.get("receivingDepots")).size());
    }

    @Test public void tenantSwitchOffKeepsLegacyPurchaseFlow() throws Exception {
        UserService users = new UserService() {
            @Override public User getCurrentUser() { return user; }
        };
        SystemConfigService offConfig = new SystemConfigService() {
            @Override public boolean getStorePurchaseFlag() { return false; }
            @Override public boolean getForceApprovalFlag() { return false; }
        };
        StorePurchaseService offService = new StorePurchaseService(db, users, new DepotService() {
            @Override public JSONArray findDepotByCurrentUser() { return new JSONArray(); }
        }, offConfig);
        assertFalse(offService.isStoreReceiptFlowActive(user, "入库", "采购"));
        assertEquals(Boolean.FALSE, offService.options().get("active"));
        // the switch only gates the new flow for ordinary receipt endpoints too
        assertTrue(service.isStoreReceiptFlowActive(user, "入库", "采购"));
        assertFalse(service.isStoreReceiptFlowActive(user, "出库", "采购"));
    }
}

package com.jsh.erp.service;

import org.junit.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.Assert.*;

/**
 * REQ-013: moving weighted average cost is kept per store (all bound warehouses share it)
 * and per SKU. Examples follow the PRD acceptance scenario.
 */
public class StoreSkuCostServiceTest {
    private JdbcTemplate db;
    private StoreSkuCostService service;

    @Before public void setup() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        db = new JdbcTemplate(ds);
        db.execute("create table jsh_store_depot(tenant_id bigint,depot_id bigint,store_id bigint)");
        db.execute("create table jsh_depot_head(id bigint primary key,tenant_id bigint,oper_time timestamp,type varchar(20),sub_type varchar(20),store_receipt_flag char,status varchar(1),delete_flag char)");
        db.execute("create table jsh_depot_item(id bigint,header_id bigint,material_id bigint,material_extend_id bigint,depot_id bigint,another_depot_id bigint,sku varchar(50),basic_number decimal(24,6),oper_number decimal(24,6),pack_ratio decimal(30,8),unit_price decimal(24,6),all_price decimal(24,6),material_type varchar(20),delete_flag char)");
        db.execute("create table jsh_material_extend(id bigint primary key,sku varchar(50))");
        db.execute("create table jsh_material_initial_stock(material_id bigint,depot_id bigint,number decimal(24,6),tenant_id bigint,delete_flag char)");
        db.execute("create table jsh_material_current_stock(id bigint auto_increment primary key,tenant_id bigint,material_id bigint,depot_id bigint,current_number decimal(24,6),current_unit_price decimal(24,6),delete_flag char)");
        db.execute("create table jsh_store_sku_cost(id bigint auto_increment primary key,tenant_id bigint not null,cost_scope varchar(32) not null,material_id bigint not null,sku varchar(100) not null default '',quantity decimal(24,6) not null default 0,amount decimal(24,8) not null default 0,unit_price decimal(24,8) not null default 0,updated_at timestamp)");

        // store 1 owns warehouses 901 + 902; store 2 owns warehouse 903; 900 is the accounting warehouse
        db.execute("insert into jsh_store_depot values(63,901,1),(63,902,1),(63,903,2)");
        db.execute("insert into jsh_material_extend values(1,'S1'),(2,'S2')");
        SystemConfigService config = new SystemConfigService() {
            @Override public boolean getStorePurchaseFlag() { return true; }
            @Override public boolean getForceApprovalFlag() { return false; }
        };
        service = new StoreSkuCostService(db, config);
    }

    private void bill(long id, String time, String type, String subType, int idx, long materialId, long extendId,
                      String sku, Long depotId, Long anotherDepotId, double basic, double oper, double unitPrice,
                      double allPrice) {
        db.update("insert into jsh_depot_head(id,tenant_id,oper_time,type,sub_type,store_receipt_flag,status,delete_flag) " +
                "values(?,63,?,?,?,'0','1','0')", id, java.sql.Timestamp.valueOf(time), type, subType);
        db.update("insert into jsh_depot_item values(?,?,?,?,?,?,?,?,?,null,?,?,null,'0')",
                (long) idx, id, materialId, extendId, depotId, anotherDepotId, sku,
                basic, oper, unitPrice, allPrice);
    }

    private double num(String sql, Object... args) {
        Number n = db.queryForObject(sql, Number.class, args);
        return n == null ? 0d : n.doubleValue();
    }

    @Test public void storeSharesCostAcrossWarehousesAndKeepsSkuIndependent() {
        long m = 500L;
        // store 1 warehouse A: 100 @10, then 100 @12 => moving average 11
        bill(1, "2026-12-01 09:00:00", "入库", "采购", 1, m, 1, "S1", 901L, null, 100, 100, 10, 1000);
        bill(2, "2026-12-02 09:00:00", "入库", "采购", 2, m, 1, "S1", 901L, null, 100, 100, 12, 1200);
        // same store, warehouse B sells 50 => valued at the shared store average 11
        bill(3, "2026-12-03 09:00:00", "出库", "销售", 3, m, 1, "S1", 902L, null, 50, 50, 0, 0);
        // store 2 buys the same material/SKU at a different price: it must stay independent
        bill(4, "2026-12-02 09:00:00", "入库", "采购", 4, m, 1, "S1", 903L, null, 10, 10, 20, 200);
        // another SKU of the same material at store 1: independent cost bucket
        bill(5, "2026-12-02 09:00:00", "入库", "采购", 5, m, 2, "S2", 902L, null, 10, 10, 30, 300);

        service.recompute(63L, m, Collections.singletonList(901L));
        service.recompute(63L, m, Collections.singletonList(903L));

        Map<String, Object> s1 = service.getCost(63L, 1L, m, "S1");
        assertNotNull(s1);
        assertEquals(0, new BigDecimal("150").compareTo(new BigDecimal(s1.get("quantity").toString())));
        assertEquals(0, new BigDecimal("1650").compareTo(new BigDecimal(s1.get("amount").toString())));
        assertEquals(0, new BigDecimal("11").compareTo(new BigDecimal(s1.get("unit_price").toString())));
        assertEquals(0, new BigDecimal("11").compareTo(service.getStoreSkuUnitPrice(63L, 1L, m, "S1")));

        Map<String, Object> s2 = service.getCost(63L, 2L, m, "S1");
        assertNotNull(s2);
        assertEquals(0, new BigDecimal("10").compareTo(new BigDecimal(s2.get("quantity").toString())));
        assertEquals(0, new BigDecimal("20").compareTo(service.getStoreSkuUnitPrice(63L, 2L, m, "S1")));

        Map<String, Object> sku2 = service.getCost(63L, 1L, m, "S2");
        assertNotNull(sku2);
        assertEquals(0, new BigDecimal("30").compareTo(service.getStoreSkuUnitPrice(63L, 1L, m, "S2")));

        // current stock per warehouse follows the shared-store ledger: 901 has 200, 902 has -50 + 10 (S2 only)
        assertEquals(200d, num("select current_number from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=901", m), 0.0001);
        // S1 average price is material level weighted across SKUs: (1650 + 300) / (150 + 10)
        double price902 = num("select current_unit_price from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=902", m);
        assertEquals((1650d + 300d) / (150d + 10d), price902, 0.0001);
    }

    @Test public void crossStoreTransferKeepsOriginalCostAndUpdatesBothStores() {
        long m = 501L;
        bill(10, "2026-12-01 09:00:00", "入库", "采购", 1, m, 1, "S1", 901L, null, 100, 100, 10, 1000);
        // move 20 pieces from store 1 warehouse A to store 2 warehouse C at original cost 10 => 200
        bill(11, "2026-12-02 09:00:00", "出库", "调拨", 2, m, 1, "S1", 901L, 903L, 20, 20, 10, 200);

        service.recompute(63L, m, Collections.singletonList(901L));
        service.recompute(63L, m, Collections.singletonList(903L));

        Map<String, Object> from = service.getCost(63L, 1L, m, "S1");
        assertEquals(0, new BigDecimal("80").compareTo(new BigDecimal(from.get("quantity").toString())));
        assertEquals(0, new BigDecimal("800").compareTo(new BigDecimal(from.get("amount").toString())));
        Map<String, Object> to = service.getCost(63L, 2L, m, "S1");
        assertEquals(0, new BigDecimal("20").compareTo(new BigDecimal(to.get("quantity").toString())));
        assertEquals(0, new BigDecimal("200").compareTo(new BigDecimal(to.get("amount").toString())));
        assertEquals(0, new BigDecimal("10").compareTo(service.getStoreSkuUnitPrice(63L, 2L, m, "S1")));
    }

    @Test public void intraStoreTransferDoesNotChangeCost() {
        long m = 502L;
        bill(20, "2026-12-01 09:00:00", "入库", "采购", 1, m, 1, "S1", 901L, null, 100, 100, 10, 1000);
        bill(21, "2026-12-02 09:00:00", "出库", "调拨", 2, m, 1, "S1", 901L, 902L, 40, 40, 10, 400);

        service.recompute(63L, m, Collections.singletonList(902L));

        Map<String, Object> cost = service.getCost(63L, 1L, m, "S1");
        assertEquals(0, new BigDecimal("100").compareTo(new BigDecimal(cost.get("quantity").toString())));
        assertEquals(0, new BigDecimal("1000").compareTo(new BigDecimal(cost.get("amount").toString())));
        assertEquals(0, new BigDecimal("10").compareTo(service.getStoreSkuUnitPrice(63L, 1L, m, "S1")));
        assertEquals(60d, num("select current_number from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=901", m), 0.0001);
        assertEquals(40d, num("select current_number from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=902", m), 0.0001);
    }

    @Test public void crossBucketTransferDoesNotOverwriteCounterpartWarehouseStock() {
        long m = 503L;
        // accounting warehouse 900 (not bound to a store) buys 100 @10
        bill(30, "2026-12-01 09:00:00", "入库", "采购", 1, m, 1, "S1", 900L, null, 100, 100, 10, 1000);
        // and transfers all 100 to store 1 warehouse 901 at original cost
        bill(31, "2026-12-02 09:00:00", "出库", "调拨", 2, m, 1, "S1", 900L, 901L, 100, 100, 10, 1000);

        service.recompute(63L, m, Collections.singletonList(900L));
        service.recompute(63L, m, Collections.singletonList(901L));

        Map<String, Object> hq = db.queryForMap("select quantity,amount from jsh_store_sku_cost where tenant_id=63 and cost_scope='D:900' and material_id=? and sku='S1'", m);
        assertEquals(0, new BigDecimal("0").compareTo(new BigDecimal(hq.get("quantity").toString())));
        assertEquals(0, new BigDecimal("0").compareTo(new BigDecimal(hq.get("amount").toString())));
        assertEquals(0d, num("select current_number from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=900", m), 0.0001);
        Map<String, Object> store = service.getCost(63L, 1L, m, "S1");
        assertEquals(0, new BigDecimal("100").compareTo(new BigDecimal(store.get("quantity").toString())));
        assertEquals(0, new BigDecimal("1000").compareTo(new BigDecimal(store.get("amount").toString())));
        assertEquals(100d, num("select current_number from jsh_material_current_stock where tenant_id=63 and material_id=? and depot_id=901", m), 0.0001);
    }
}

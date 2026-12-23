package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.datasource.entities.Depot;
import org.junit.Before;
import org.junit.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.Assert.*;

public class StoreDepotServiceTest {
    private StoreDepotService service;
    private JdbcTemplate db;
    private TransactionTemplate tx;
    private User user;
    private JSONArray visible;

    @Before
    public void setup() throws Exception {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        db = new JdbcTemplate(ds);
        db.execute("create table jsh_depot(id bigint auto_increment primary key, tenant_id bigint, name varchar(32), " +
                "type int, enabled boolean, delete_flag varchar(1), is_default boolean default false)");
        db.execute("insert into jsh_depot(id,tenant_id,name,type,enabled,delete_flag) values (1,10,'A',0,true,'0'),(2,10,'B',0,true,'0')," +
                "(3,10,'C',0,true,'0'),(4,20,'D',0,true,'0'),(5,10,'E',0,false,'0'),(6,10,'F',0,true,'1')");
        ResourceDatabasePopulator migration = new ResourceDatabasePopulator(
                new FileSystemResource("docs/migrations/001_store_depot.sql"),
                new FileSystemResource("docs/migrations/002_store_hierarchy.sql"));
        migration.execute(ds);
        migration.execute(ds);
        user = new User();
        user.setId(10L);
        user.setTenantId(10L);
        UserService users = new UserService() {
            @Override public User getCurrentUser() { return user; }
        };
        DepotService access = new DepotService() {
            @Override public JSONArray findDepotByCurrentUser() { return visible; }
        };
        allow(1,2,3,4,5,6);
        service = new StoreDepotService(db, users, access);
    }

    private void allow(int... ids) throws Exception {
        JSONArray list = new JSONArray();
        for (int id : ids) {
            JSONObject row = new JSONObject();
            row.put("id", id);
            list.add(row);
        }
        visible = list;
    }

    private Long bind(String code, Long storeId, Long... ids) {
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.code = code;
        input.name = "门店";
        input.storeId = storeId;
        input.depotIds = Arrays.asList(ids);
        return tx.execute(status -> {
            try { return service.bind(input); }
            catch (RuntimeException ex) { throw ex; }
            catch (Exception ex) { throw new AssertionError(ex); }
        });
    }

    @Test
    public void createAndAppendWithoutChangingAccess() throws Exception {
        Long storeId = bind("S1", null, 1L, 2L);
        assertEquals(storeId, bind(null, storeId, 3L));
        assertEquals(3, db.queryForObject("select count(*) from jsh_store_depot", Integer.class).intValue());
        user.setId(11L);
        allow(2);
        Map<String,Object> options = service.options();
        assertEquals(1, ((List<?>)options.get("stores")).size());
        List<?> rows = (List<?>)options.get("depots");
        assertEquals(1, rows.size());
        assertEquals(storeId, ((Map<?,?>)rows.get(0)).get("storeId"));
    }

    @Test
    public void regionMovePreservesDepotOwnershipAndFiltersRegionList() throws Exception {
        Long storeId = bind("S1", null, 1L, 2L);
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.code = "EAST";
        input.name = "华东";
        service.createRegion(input);
        input.code = "WEST";
        input.name = "西区";
        service.createRegion(input);
        input.storeId = storeId;
        input.regionId = db.queryForObject("select id from jsh_store_region where code='EAST'", Long.class);
        service.moveStore(input);
        user.setId(11L);
        allow(1);
        assertEquals(1, ((List<?>)service.options().get("regions")).size());
        assertEquals(input.regionId, db.queryForObject("select region_id from jsh_store_region_link",Long.class));
        user.setId(10L);
        input.regionId = null;
        service.moveStore(input);
        assertNull(db.queryForObject("select region_id from jsh_store_region_link", Long.class));
        assertEquals(2, db.queryForObject("select count(*) from jsh_store_depot where store_id=?", Integer.class,storeId).intValue());
    }

    @Test(expected = IllegalArgumentException.class)
    public void foreignRegionCannotReceiveLocalStore() throws Exception {
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.storeId = bind("S1", null, 1L);
        input.regionId = 99L;
        db.update("insert into jsh_store_region(id,tenant_id,code,name,created_by) values(99,20,'R','R',20)");
        service.moveStore(input);
    }

    @Test
    public void physicalHeadOfficeAndStoreClaimsAreExclusive() throws Exception {
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.depotIds = Arrays.asList(1L, 2L);
        service.bindHeadOffice(input);
        try { bind("S1", null, 1L); fail(); } catch (DuplicateKeyException expected) {
            assertEquals(2, db.queryForObject("select count(*) from jsh_hq_depot", Integer.class).intValue());
        }
        bind("S1", null, 3L);
        input.depotIds = Collections.singletonList(3L);
        try { service.bindHeadOffice(input); fail(); } catch (DuplicateKeyException expected) {
            assertEquals(1, db.queryForObject("select count(*) from jsh_store_depot", Integer.class).intValue());
        }
        user.setId(11L);
        allow(1);
        List<?> rows = (List<?>)service.options().get("depots");
        assertEquals(1, rows.size());
        assertEquals("HQ_PHYSICAL", ((Map<?,?>)rows.get(0)).get("purpose"));
    }

    private void createAccounting(String name) {
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.name = name;
        tx.execute(status -> {
            try { service.createAccounting(input); }
            catch (RuntimeException ex) { throw ex; }
            catch (Exception ex) { throw new AssertionError(ex); }
            return null;
        });
    }

    @Test
    public void singleAccountingPerTenantCannotAppearAsPhysical() throws Exception {
        createAccounting("总仓");
        try { createAccounting("重复总仓"); fail(); } catch (DuplicateKeyException expected) {
            assertEquals(1, db.queryForObject("select count(*) from jsh_depot where type=90", Integer.class).intValue());
        }
        assertEquals(1, ((List<?>)service.options().get("accounting")).size());
        Long virtualId = db.queryForObject("select id from jsh_depot where type=90",Long.class);
        allow(virtualId.intValue());
        assertTrue(((List<?>)service.options().get("depots")).isEmpty());
        try { bind("S1", null, virtualId); fail(); } catch (IllegalArgumentException expected) {
            assertEquals(0, db.queryForObject("select count(*) from jsh_store_depot",Integer.class).intValue());
        }
        user.setId(20L);
        user.setTenantId(20L);
        createAccounting("总仓");
        assertEquals(1, ((List<?>)service.options().get("accounting")).size());
    }

    @Test
    public void manualBillValidatesBothDepots() throws Exception {
        DepotService validator = new DepotService() {
            @Override public JSONArray findDepotByCurrentUser() { return visible; }
        };
        allow(1,2);
        validator.validateBillDepots(JSONArray.parseArray("[{depotId:1,anotherDepotId:2}]"));
        for (String row : Arrays.asList("[{depotId:90}]", "[{depotId:1,anotherDepotId:90}]")) {
            try { validator.validateBillDepots(JSONArray.parseArray(row)); fail(); }
            catch (com.jsh.erp.exception.BusinessRunTimeException expected) { assertEquals(403, expected.getCode()); }
        }
    }

    @Test
    public void initialStockOnlyAcceptsPhysicalOptions() throws Exception {
        Depot real = new Depot();
        real.setId(1L);
        DepotService validator = new DepotService() {
            @Override public List<Depot> getAllList() { return Collections.singletonList(real); }
        };
        validator.validateInitialStock(JSONObject.parseObject("{stock:[{id:1,initStock:4}]}"));
        try {
            validator.validateInitialStock(JSONObject.parseObject("{stock:[{id:90,initStock:4}]}"));
            fail();
        } catch (com.jsh.erp.exception.BusinessRunTimeException expected) {
            assertEquals(400, expected.getCode());
        }
    }

    @Test
    public void rejectsUnauthorizedHierarchyChanges() throws Exception {
        user.setId(11L);
        StoreDepotService.Binding input = new StoreDepotService.Binding();
        input.name = "总部";
        input.code = "AREA";
        input.depotIds = Collections.singletonList(1L);
        for (int mode = 0; mode < 4; mode++) {
            try {
                if (mode == 0) service.createRegion(input);
                if (mode == 1) service.moveStore(input);
                if (mode == 2) service.createAccounting(input);
                if (mode == 3) service.bindHeadOffice(input);
                fail();
            } catch (SecurityException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test
    public void simultaneousClaimsHaveOneWinner() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CyclicBarrier ready = new CyclicBarrier(2);
        try {
            Callable<Boolean> claim = () -> {
                ready.await(5, TimeUnit.SECONDS);
                try {
                    bind(UUID.randomUUID().toString().substring(0, 16), null, 1L);
                    return true;
                } catch (DuplicateKeyException expected) {
                    return false;
                }
            };
            Future<Boolean> first = pool.submit(claim);
            Future<Boolean> second = pool.submit(claim);
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(1, db.queryForObject("select count(*) from jsh_store", Integer.class).intValue());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void conflictRollsBackStoreAndEarlierBinding() {
        bind("S1", null, 2L);
        try { bind("S2", null, 1L, 2L); fail(); }
        catch (DuplicateKeyException expected) {
            assertEquals(1, db.queryForObject("select count(*) from jsh_store", Integer.class).intValue());
            assertEquals(1, db.queryForObject("select count(*) from jsh_store_depot", Integer.class).intValue());
        }
    }

    @Test
    public void rejectsForeignInactiveDeletedAndDuplicateIds() {
        for (Long id : Arrays.asList(1L,4L,5L,6L)) {
            try { bind("S1", null, 1L, id); fail(); }
            catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        }
        assertEquals(0, db.queryForObject("select count(*) from jsh_store", Integer.class).intValue());
    }

    @Test(expected = SecurityException.class)
    public void rejectsNonOwner() {
        user.setId(12L);
        bind("S1", null, 1L);
    }

    @Test(expected = SecurityException.class)
    public void rejectsUnauthorizedDepot() throws Exception {
        allow(2);
        bind("S1", null, 1L);
    }

    @Test
    public void storeScopeDoesNotCrossTenants() throws Exception {
        Long first = bind("S1", null, 1L);
        user.setId(20L);
        user.setTenantId(20L);
        assertTrue(((List<?>)service.options().get("stores")).isEmpty());
        try { bind(null, first, 4L); fail(); }
        catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        assertNotEquals(first, bind("S1", null, 4L));
    }
}

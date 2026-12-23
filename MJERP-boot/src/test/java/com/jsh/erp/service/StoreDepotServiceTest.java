package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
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
        db.execute("create table jsh_depot(id bigint primary key, tenant_id bigint, name varchar(32), " +
                "type int, enabled boolean, delete_flag varchar(1))");
        db.execute("insert into jsh_depot values (1,10,'A',0,true,'0'),(2,10,'B',0,true,'0')," +
                "(3,10,'C',0,true,'0'),(4,20,'D',0,true,'0'),(5,10,'E',0,false,'0'),(6,10,'F',0,true,'1')");
        ResourceDatabasePopulator migration = new ResourceDatabasePopulator(
                new FileSystemResource("docs/migrations/001_store_depot.sql"));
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

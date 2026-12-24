package com.jsh.erp.service;

import com.jsh.erp.config.JobAccessConfig;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.exception.BusinessRunTimeException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.context.request.*;

import java.io.InputStream;
import java.util.*;
import static org.junit.Assert.*;

public class JobAccessTest {
    private JdbcTemplate db;
    private JobAccessService jobs;
    private JobAccessConfig guard;
    private JobBillGuard bills;
    private User owner;
    private User employee;
    private MockHttpServletRequest req;

    private User user(long id) {
        User u = new User();
        u.setTenantId(10L);
        u.setStatus((byte)0);
        u.setId(id);
        return u;
    }

    @Before public void setup() {
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() +
                ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        db = new JdbcTemplate(ds);
        db.execute("create table jsh_depot(id bigint primary key, name varchar(20),type int,tenant_id bigint,enabled boolean,delete_flag char)");
        db.execute("create table jsh_user(id bigint primary key,tenant_id bigint,delete_flag char)");
        db.execute("create table jsh_orga_user_rel(tenant_id bigint,orga_id bigint,user_id bigint,delete_flag char)");
        db.execute("create table jsh_depot_head(id bigint,tenant_id bigint,creator bigint,number varchar(10),type varchar(10),sub_type varchar(10),store_receipt_flag char default '0',source_header_id bigint,delete_flag char)");
        db.execute("create table jsh_depot_item(id bigint,tenant_id bigint,header_id bigint,depot_id bigint,receive_depot_id bigint,another_depot_id bigint,delete_flag char)");
        db.execute("insert into jsh_user values (11,10,'0'),(21,20,'0')");
        db.execute("insert into jsh_depot values (1,'A',0,10,true,'0'),(2,'A2',0,10,true,'0')," +
                "(3,'B',0,10,true,'0'),(4,'Other',0,20,true,'0'),(5,'HQ',90,10,true,'0'),(6,'Disabled',0,10,false,'0')");
        db.execute("insert into jsh_orga_user_rel values(10,1,11,'0'),(10,1,12,'0'),(20,1,21,'0')");
        for(String script : Arrays.asList("001_store_depot","002_store_hierarchy","003_job_access")) {
            ResourceDatabasePopulator p = new ResourceDatabasePopulator(new FileSystemResource("docs/migrations/"+script+".sql"));
            p.execute(ds);
            p.execute(ds);
        }
        db.execute("insert into jsh_store(id,tenant_id,code,name,created_by) values (1,10,'A','A',10),(2,10,'B','B',10)");
        db.execute("insert into jsh_store_depot values(10,1,1,10,now()),(10,2,1,10,now()),(10,3,2,10,now())");
        db.execute("insert into jsh_store_region(id,tenant_id,code,name,created_by) values(7,10,'R','R',10)");
        db.execute("insert into jsh_store_region_link values(10,1,7,10,now())");
        db.execute("insert into jsh_depot_head(id,tenant_id,creator,number,type,sub_type,store_receipt_flag,delete_flag) values" +
                "(1,10,12,'A','入库','采购','0','0'),(2,10,11,'B','入库','采购','0','0'),(3,10,12,'MIX','入库','采购','0','0')," +
                "(4,10,11,'SELF','入库','采购','0','0')");
        db.execute("insert into jsh_depot_item(id,tenant_id,header_id,depot_id,receive_depot_id,another_depot_id,delete_flag) values" +
                "(1,10,1,1,null,null,'0'),(2,10,2,3,null,null,'0'),(3,10,3,1,null,null,'0')," +
                "(4,10,3,3,null,null,'0'),(5,10,4,1,null,null,'0')");
        owner = user(10);
        employee = user(11);
        UserService users = new UserService() {
            @Override public User getCurrentUser() { return owner; }
        };
        jobs = new JobAccessService(db, users);
        bills = new JobBillGuard(db);
        guard = new JobAccessConfig(jobs, bills, users);
        req = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @After public void close() { RequestContextHolder.resetRequestAttributes(); }

    private JobAccessService.Assignment job(String kind, long id, String... rights) {
        JobAccessService.Assignment a = new JobAccessService.Assignment();
        a.kind = kind;
        a.scopeId = id;
        a.name = kind + id;
        a.creators = "ALL";
        a.rights = new ArrayList<>(Arrays.asList(rights));
        a.rights.add("VIEW");
        return a;
    }

    private void grant(JobAccessService.Assignment... jobsToSave) throws Exception {
        JobAccessService.Policy policy = jobs.policy(11L);
        policy.jobs = Arrays.asList(jobsToSave);
        jobs.save(policy);
    }

    private JobAccess active(int index) throws Exception {
        JobAccessService.Assignment a = jobs.policy(11L).jobs.get(index);
        JobAccess scope = jobs.resolve(employee,a.id.toString());
        req.setAttribute(JobAccess.KEY, scope);
        return scope;
    }

    private interface Call { void run() throws Exception; }
    private void denied(Call c) throws Exception {
        try { c.run(); fail("expected denial"); }
        catch (BusinessRunTimeException e) { assertEquals(403,e.getCode()); }
    }

    @Test public void actionsAreNotCombinedAcrossStores() throws Exception {
        grant(job("STORE",1,"APPROVE"),job("STORE",2,"WRITE"));
        req.setMethod("POST");
        JobAccess a = active(0);
        guard.authorize(a,"/depotHead/batchSetStatus",req);
        bills.checkIds("1",true);
        denied(() -> bills.checkIds("1,2",true));
        denied(() -> bills.checkIds("4",true));
        denied(() -> bills.byNumber(a,"MIX"));
        JobAccess b = active(1);
        denied(() -> guard.authorize(b,"/depotHead/batchSetStatus",req));
        denied(() -> bills.edit("{status:'1'}","[{depotId:3}]",false));
        bills.edit("{status:'0'}","[{depotId:3}]",false);
        denied(() -> bills.edit("{}","[{depotId:1}]",false));
    }

    @Test public void revokeDoesNotFallBackToLegacy() throws Exception {
        assertNull(jobs.resolve(employee,null));
        grant(job("STORE",1));
        String old = jobs.policy(11L).jobs.get(0).id.toString();
        grant(job("STORE",2));
        denied(() -> jobs.resolve(employee,old));
        grant();
        denied(() -> jobs.resolve(employee,null));
        assertEquals(3,db.queryForObject("select count(*) from jsh_job_history",Integer.class).intValue());
    }

    @Test public void rejectsForeignInactiveOrAccountingAndNonOwner() throws Exception {
        for(long id : new long[]{4,5,6}) denied(() -> grant(job("DEPOT",id)));
        denied(() -> jobs.policy(21L));
        denied(() -> jobs.policy(10L));
        owner=employee;
        denied(() -> jobs.choices());
        denied(() -> jobs.policy(11L));
    }

    @Test public void regionMembershipIsLive() throws Exception {
        grant(job("REGION",7));
        assertEquals(new HashSet<>(Arrays.asList(1L,2L)),active(0).depots);
        db.execute("update jsh_store_region_link set region_id=null");
        JobAccess a=active(0);
        assertTrue(a.depots.isEmpty());
        req.setMethod("GET");
        denied(() -> guard.authorize(a,"/depotHead/list",req));
    }

    @Test public void destinationDoesNotGrantStockOrExportAccess() throws Exception {
        JobAccessService.Assignment a = job("DEPOT",1,"WRITE","EXPORT");
        a.destinations=Arrays.asList(3L);
        grant(a);
        JobAccess scope=active(0);
        bills.edit("{}","[{depotId:1,anotherDepotId:3}]",false);
        denied(() -> bills.edit("{}","[{depotId:3,anotherDepotId:1}]",false));
        assertEquals(1,jobs.destinationOptions().size());
        req.setMethod("GET");
        req.setParameter("depotIds","1,3");
        denied(() -> guard.authorize(scope,"/depotItem/exportDetailByDepotIdsAndMaterialId",req));
        req.setParameter("depotIds","1");
        guard.authorize(scope,"/depotItem/exportDetailByDepotIdsAndMaterialId",req);
        denied(() -> bills.byId(scope,2L,false));
    }

    @Test public void creatorScopeAndReadOnly() throws Exception {
        JobAccessService.Assignment audit=job("STORE",1);
        audit.name="审计人员";
        audit.creators="SELF";
        grant(audit);
        JobAccess scope=active(0);
        bills.byNumber(scope,"SELF");
        denied(() -> bills.byNumber(scope,"A"));
        req.setMethod("POST");
        denied(() -> guard.authorize(scope,"/depotHead/addDepotHeadAndDetail",req));
        denied(() -> guard.authorize(scope,"/accountHead/addAccountHeadAndDetail",req));
        audit.creators="DEPARTMENT";
        grant(audit);
        assertEquals(new HashSet<>(Arrays.asList(11L,12L)),active(0).creators);
        audit.rights.add("WRITE");
        denied(() -> grant(audit));
    }

    @Test public void financeIsScopedToHeadOfficeAndPaymentSeparate() throws Exception {
        denied(() -> grant(job("DEPOT",1,"FINANCE","PAY")));
        grant(job("ALL",0,"FINANCE","PAY"));
        JobAccess scope=active(0);
        req.setMethod("POST");
        guard.authorize(scope,"/accountHead/addAccountHeadAndDetail",req);
        denied(() -> guard.authorize(scope,"/accountHead/batchSetStatus",req));
        scope.requirePaymentDraft("0");
        denied(() -> scope.requirePaymentDraft("1"));
        assertEquals("1",scope.buttons("/financial/money_out","1,2,3,7"));
        scope.rights.add("APPROVE");
        denied(() -> scope.requireApprover(11L));
        scope.requireApprover(12L);
        assertFalse(scope.depots.contains(5L));
    }

    @Test public void requestInterceptorReloadsSelectedJobAndRejectsStaleId() throws Exception {
        grant(job("STORE",1,"APPROVE"),job("STORE",2,"WRITE"));
        String selected = jobs.policy(11L).jobs.get(1).id.toString();
        HandlerMethod handler = new HandlerMethod(jobs, "mine");
        req.addHeader("X-Access-Token","test");
        req.addHeader("X-Job-Id",selected);
        req.setMethod("GET");
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/depot/info");
        req.setParameter("id","3");
        owner = employee;
        assertTrue(guard.preHandle(req,new MockHttpServletResponse(),handler));
        assertEquals(Collections.singleton(3L), JobAccess.current().depots);
        req.setParameter("id","1");
        MockHttpServletResponse rejected = new MockHttpServletResponse();
        assertFalse(guard.preHandle(req,rejected,handler));
        assertEquals(403,rejected.getStatus());
        owner = user(10);
        grant(job("STORE",1));
        owner = employee;
        assertFalse(guard.preHandle(req,new MockHttpServletResponse(),handler));
    }

    @Test(expected=IllegalArgumentException.class)
    public void staleFormCannotOverwriteNewPolicy() throws Exception {
        JobAccessService.Policy old=jobs.policy(11L);
        grant(job("DEPOT",1));
        jobs.save(old);
    }

    @Test public void mapperBindsScopesBeforePagination() throws Exception {
        Configuration config=new Configuration();
        for (String file : Arrays.asList("DepotHeadMapper","DepotHeadMapperEx","MaterialCurrentStockMapperEx")) {
            String path="mapper_xml/"+file+".xml";
            try (InputStream stream=getClass().getClassLoader().getResourceAsStream(path)) {
                new XMLMapperBuilder(stream,config,path,config.getSqlFragments()).parse();
            }
        }
        String ns="com.jsh.erp.datasource.mappers.";
        String method=ns+"DepotHeadMapperEx.getDetailByNumber";
        Map<String,Object> args=new HashMap<>();
        args.put("number","A");
        assertFalse(config.getMappedStatement(method).getBoundSql(args).getSql().contains("denied.depot_id"));
        JobAccessService.Assignment a=job("STORE",1);
        a.creators="DEPARTMENT";
        grant(a);
        active(0);
        String sql=config.getMappedStatement(method).getBoundSql(args).getSql();
        assertTrue(sql.contains("denied.depot_id"));
        assertTrue(sql.contains("dh.creator in"));
        args.put("materialIdList",Arrays.asList(1L));
        assertTrue(config.getMappedStatement(ns+"MaterialCurrentStockMapperEx.getCurrentStockMapByIdList")
                .getBoundSql(args).getSql().contains("depot_id in"));
    }
}

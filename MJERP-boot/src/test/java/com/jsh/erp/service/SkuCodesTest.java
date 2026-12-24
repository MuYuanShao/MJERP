package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.jsh.erp.datasource.entities.*;
import com.jsh.erp.exception.BusinessRunTimeException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.*;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.io.InputStream;
import static org.junit.Assert.*;

public class SkuCodesTest {
    private JdbcTemplate db;
    private TransactionTemplate tx;
    private CodeRuleService codes;
    private SkuCatalogService catalog;
    private User user;
    private Unit unit;

    @Before public void setup() {
        DriverManagerDataSource ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() +
                ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
        db = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        new ResourceDatabasePopulator(new FileSystemResource("docs/migrations/004_sku_codes.sql")).execute(ds);
        user = new User();
        user.setTenantId(11L);
        user.setId(11L);
        codes = new CodeRuleService(db,new UserService() {
            @Override public User getCurrentUser() { return user; }
        });
        unit = new Unit();
        unit.setId(3L);
        unit.setBasicUnit("瓶");
        unit.setOtherUnit("提");
        unit.setRatio(new BigDecimal("6"));
        unit.setOtherUnitTwo("箱");
        unit.setRatioTwo(new BigDecimal("24"));
        catalog = new SkuCatalogService(db,codes,new UnitService() {
            @Override public Unit getUnit(long id) { return unit; }
        });
        db.execute("create table jsh_material(id bigint,tenant_id bigint,name varchar(30),unit_id bigint,delete_flag char)");
        db.execute("insert into jsh_material values (2,11,'Milk',3,'0')");
        db.execute("create table jsh_material_extend(id bigint,material_id bigint,tenant_id bigint,sku varchar(20),commodity_unit varchar(20),bar_code varchar(40),delete_flag char)");
        db.execute("insert into jsh_material_extend values (1,2,11,'A','瓶','00000001','0'),(2,2,11,'A','箱','00000002','0'),(3,2,11,'B','瓶','00000003','0')");
        db.execute("insert into jsh_sku_barcode values (11,'00000001',1,false),(11,'00000002',2,false),(11,'00000003',3,false)");
    }

    @Test public void quantityUsesBaseAndKeepsHistoricalValue() {
        BigDecimal old = SkuUnits.basic(unit,"箱","箱",BigDecimal.TEN);
        assertEquals(new BigDecimal("245"),old.add(SkuUnits.basic(unit,"瓶","瓶",new BigDecimal("5"))));
        unit.setRatioTwo(new BigDecimal("20"));
        assertEquals(new BigDecimal("20"),SkuUnits.basic(unit,"箱","箱",BigDecimal.ONE));
        assertEquals(new BigDecimal("240"),old);
    }

    @Test(expected=BusinessRunTimeException.class)
    public void rejectsWrongPackageForCode() { SkuUnits.basic(unit,"瓶","箱",BigDecimal.ONE); }

    @Test(expected=BusinessRunTimeException.class)
    public void rejectsDuplicateUnits() { unit.setOtherUnitTwo("提"); SkuUnits.factors(unit); }

    @Test(expected=BusinessRunTimeException.class)
    public void rejectsInvalidRatio() { unit.setRatio(BigDecimal.ZERO); SkuUnits.factors(unit); }

    @Test public void chainedUnitsAreFlattenedExactly() {
        unit.setRatioTwo(new BigDecimal("4"));
        unit.setOtherUnitThree("托");
        unit.setRatioThree(new BigDecimal("50"));
        SkuUnits.normalize(unit,true);
        assertEquals(new BigDecimal("24"),unit.getRatioTwo());
        assertEquals(new BigDecimal("1200"),unit.getRatioThree());
    }

    @Test public void requiresCompleteMatrix() {
        JSONArray rows = JSONArray.parseArray("[{sku:'A',commodityUnit:'瓶',barCode:'0001'},"+
                "{sku:'A',commodityUnit:'提',barCode:'0002'},{sku:'A',commodityUnit:'箱',barCode:'0003'}]");
        SkuUnits.validate(rows,unit,null);
        rows.getJSONObject(1).put("sku","B");
        try { SkuUnits.validate(rows,unit,null); fail(); } catch (BusinessRunTimeException expected) { assertEquals(400, expected.getCode()); }
    }

    @Test public void differentPackagesConsumeSameSkuOnly() {
        DepotItem item = new DepotItem();
        item.setMaterialId(2L);
        item.setDepotId(1L);
        item.setSku("A");
        item.setBasicNumber(new BigDecimal("24"));
        Map<List<Object>,BigDecimal> totals=new HashMap<>();
        SkuUnits.accumulate(totals,item);
        item.setBasicNumber(BigDecimal.ONE);
        assertEquals(new BigDecimal("25"),SkuUnits.accumulate(totals,item));
        item.setSku("B");
        assertEquals(BigDecimal.ONE,SkuUnits.accumulate(totals,item));
    }

    @Test public void aliasesAndDefaultsStayWithTheirOwnSku() throws Exception {
        SkuCatalogService.Settings settings=new SkuCatalogService.Settings();
        settings.materialId=2;
        settings.rows=catalog.list(2);
        assertTrue(settings.rows.get(0).retail);
        assertTrue(settings.rows.get(1).purchase);
        settings.rows.get(0).aliases.add("00000011");
        catalog.configure(settings);
        assertEquals("00000001",catalog.canonical(11,"00000011"));
        assertEquals("00000011",catalog.canonical(12,"00000011"));
        assertEquals(1,catalog.list(2).get(0).aliases.size());
        MaterialVo4Unit scan=new MaterialVo4Unit();
        scan.setId(2L); scan.setSku("A"); scan.setMeId(2L);
        catalog.attachRetail(scan);
        assertEquals("00000001",scan.getRetailBarCode());
        assertEquals(24,scan.getRetailQuantity().intValueExact());
    }

    @Test(expected=DuplicateKeyException.class)
    public void aliasCannotReusePrimaryCode() throws Exception {
        SkuCatalogService.Settings settings=new SkuCatalogService.Settings();
        settings.materialId=2;
        settings.rows=catalog.list(2);
        settings.rows.get(0).aliases.add("00000002");
        catalog.configure(settings);
    }

    @Test public void ruleAndManualCodes() throws Exception {
        CodeRuleService.Rule r=new CodeRuleService.Rule();
        r.kind="PRODUCT"; r.period="MONTH"; r.dateFormat="MONTH"; r.width=5; r.prefix="SKU";
        codes.save(r);
        codes.assign("PRODUCT",2L,"000123");
        assertEquals("000123",codes.objects("PRODUCT").get(0).get("code"));
        assertTrue(codes.allocate("PRODUCT","",1).get(0).matches("SKU[0-9]{11}"));
        r.dateFormat="YEAR";
        try { codes.save(r); fail(); } catch(BusinessRunTimeException expected) { assertEquals(400, expected.getCode()); }
        db.update("insert into jsh_material values(3,11,'Milk B',3,'0')");
        try { codes.assign("PRODUCT",3L,"000123"); fail(); } catch(DuplicateKeyException expected) {
            assertEquals(1,db.queryForObject("select count(*) from jsh_master_code",Integer.class).intValue());
        }
    }

    @Test public void concurrentIssuance() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(4);
        try {
            List<Future<List<String>>> results=new ArrayList<>();
            for(int i=0;i<4;i++) results.add(pool.submit(() -> tx.execute(status -> {
                try {return codes.allocate("BARCODE","",10);} catch(Exception e) {throw new RuntimeException(e);}
            })));
            Set<String> all=new HashSet<>();
            for(Future<List<String>> task:results) all.addAll(task.get(15,TimeUnit.SECONDS));
            assertEquals(40,all.size());
        } finally { pool.shutdownNow(); }
    }

    @Test public void actualStockMapperCombinesPacksAndSeparatesFlavours() throws Exception {
        db.execute("create table jsh_depot_head(id bigint, type varchar(10),sub_type varchar(10), store_receipt_flag char, status varchar(1), delete_flag char)");
        db.execute("create table jsh_depot_item(header_id bigint,material_extend_id bigint,material_id bigint,tenant_id bigint,sku varchar(20),depot_id bigint,another_depot_id bigint,basic_number decimal(24,6),delete_flag char,material_type varchar(20))");
        db.execute("insert into jsh_depot_head values(1,'入库','采购','0','1','0'),(2,'出库','其它','0','1','0')");
        db.execute("insert into jsh_depot_item values(1,2,2,11,'A',1,null,24,'0',null),(1,1,2,11,'A',1,null,1,'0',null),(1,3,2,11,'B',1,null,10,'0',null),(2,1,2,11,'A',1,null,3,'0',null)");
        Configuration config=new Configuration(new Environment("test",new JdbcTransactionFactory(),db.getDataSource()));
        for (String file:Arrays.asList("DepotItemMapper","DepotItemMapperEx")) {
            String path="mapper_xml/"+file+".xml";
            try(InputStream stream=getClass().getClassLoader().getResourceAsStream(path)){
                new XMLMapperBuilder(stream,config,path,config.getSqlFragments()).parse();
            }
        }
        try(SqlSession session=new SqlSessionFactoryBuilder().build(config).openSession()){
            Map<String,Object> params=new HashMap<>();
            params.put("depotList",Collections.singletonList(1L));
            params.put("forceFlag",false);
            params.put("inOutManageFlag",false);
            for(long id=1;id<=3;id++){
                params.put("meId",id);
                com.jsh.erp.datasource.vo.DepotItemVo4Stock result=session.selectOne(
                        "com.jsh.erp.datasource.mappers.DepotItemMapperEx.getSkuStockByParamWithDepotList",params);
                assertEquals(id==3 ? 10 : 22, result.getInTotal().subtract(result.getOutTotal()).intValueExact());
            }
        }
    }
}

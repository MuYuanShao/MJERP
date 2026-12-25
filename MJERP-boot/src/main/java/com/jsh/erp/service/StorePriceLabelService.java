package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.exception.BusinessRunTimeException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * REQ-002/003/004 基础能力：
 * 门店差异化零售价（按生效时间取有效门店价，否则回退总部价）与商品标签折算/打印/补打历史。
 */
@Service
public class StorePriceLabelService {
    private final JdbcTemplate db;
    private final UserService users;
    private static final Set<String> TEMPLATE_FIELDS = new LinkedHashSet<>(Arrays.asList("name", "spec", "unit", "barcode", "price", "store"));

    public StorePriceLabelService(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    public static class Template {
        public long id;
        public String code, name, fields, barcodeType, published;
        public BigDecimal widthMm, heightMm;
        public int version;
    }

    public static class PriceRow {
        public long extendId, materialId;
        public String materialName, standard, model, sku, retailUnit, barCode;
        public BigDecimal hqPrice, storePrice, effectivePrice;
        public String priceSource, effectiveTime;
    }

    public static class LabelRow {
        public long itemId, materialId;
        public Long storeId;
        public String materialName, standard, model, sku, retailUnit, barCode, priceSource, effectiveTime, storeName;
        public BigDecimal factor, basicQty, price;
        public int defaultCount, count;
        public List<String> issues = new ArrayList<>();
        public String specText;
    }

    private User currentUser() throws Exception {
        User u = users.getCurrentUser();
        if (u == null || u.getTenantId() == null || u.getTenantId() <= 0) {
            throw new BusinessRunTimeException(400, "请使用租户账号操作门店价格与标签");
        }
        return u;
    }

    private void requireManage(User u) {
        boolean owner = u.getId() != null && u.getId().equals(u.getTenantId());
        JobAccess job = JobAccess.current();
        boolean admin = job != null && job.rights.contains("ADMIN");
        if (!owner && !admin) {
            throw new BusinessRunTimeException(403, "仅租户管理员或租户主账号可以维护门店价格与标签模板");
        }
    }

    private static BusinessRunTimeException error(String reason) {
        return new BusinessRunTimeException(400, reason);
    }

    // ------------------------------------------------------------------ 门店价格
    public List<PriceRow> listPrices(long storeId, Long materialId, String keyword) throws Exception {
        User u = currentUser();
        long tenant = u.getTenantId();
        ensureStore(tenant, storeId);
        StringBuilder sql = new StringBuilder();
        sql.append("select e.id extend_id,e.material_id,m.name material_name,m.standard,m.model,coalesce(e.sku,'') sku,")
                .append("e.commodity_unit retail_unit,e.bar_code,e.commodity_decimal hq_price,sp.price store_price,sp.effective_time ")
                .append("from jsh_material_extend e ")
                .append("join jsh_material m on m.tenant_id=e.tenant_id and m.id=e.material_id ")
                .append("left join jsh_sku_usage p on p.tenant_id=e.tenant_id and p.material_id=e.material_id and p.sku=coalesce(e.sku,'') ")
                .append("left join jsh_store_price sp on sp.id=(select sp2.id from jsh_store_price sp2 where sp2.tenant_id=e.tenant_id ")
                .append("and sp2.store_id=? and sp2.material_id=e.material_id and sp2.sku=coalesce(e.sku,'') and sp2.retail_unit=e.commodity_unit ")
                .append("and sp2.effective_time<=NOW() order by sp2.effective_time desc,sp2.id desc limit 1) ")
                .append("where e.tenant_id=? and e.delete_flag='0' and m.delete_flag='0' ")
                .append("and (p.retail_id=e.id or (p.retail_id is null and e.default_flag='1')) ");
        List<Object> args = new ArrayList<>();
        args.add(storeId);
        args.add(tenant);
        if (materialId != null && materialId > 0) {
            sql.append("and e.material_id=? ");
            args.add(materialId);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            sql.append("and (m.name like ? or e.bar_code like ? or coalesce(e.sku,'') like ?) ");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append("order by e.material_id,e.sku,e.id limit 500");
        return db.query(sql.toString(), (rs, i) -> {
            PriceRow r = new PriceRow();
            r.extendId = rs.getLong("extend_id");
            r.materialId = rs.getLong("material_id");
            r.materialName = rs.getString("material_name");
            r.standard = rs.getString("standard");
            r.model = rs.getString("model");
            r.sku = rs.getString("sku");
            r.retailUnit = rs.getString("retail_unit");
            r.barCode = rs.getString("bar_code");
            r.hqPrice = rs.getBigDecimal("hq_price");
            r.storePrice = rs.getBigDecimal("store_price");
            r.effectivePrice = r.storePrice != null ? r.storePrice : r.hqPrice;
            r.priceSource = r.storePrice != null ? "STORE" : (r.hqPrice != null ? "HQ" : "");
            Timestamp t = rs.getTimestamp("effective_time");
            r.effectiveTime = t == null ? null : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(t);
            return r;
        }, args.toArray());
    }

    @Transactional(rollbackFor = Exception.class)
    public void savePrice(JSONObject input) throws Exception {
        User u = currentUser();
        requireManage(u);
        long tenant = u.getTenantId();
        long storeId = input.getLongValue("storeId");
        long materialId = input.getLongValue("materialId");
        String sku = Objects.toString(input.getString("sku"), "").trim();
        String retailUnit = input.getString("retailUnit");
        BigDecimal price = input.getBigDecimal("price");
        if (storeId <= 0 || materialId <= 0 || retailUnit == null || retailUnit.trim().isEmpty()) {
            throw error("门店、商品和零售单位不能为空");
        }
        if (price == null || price.signum() < 0) throw error("门店零售价不能为空且不能为负数");
        if (price.stripTrailingZeros().scale() > 6) throw error("门店零售价最多保留六位小数");
        ensureStore(tenant, storeId);
        Integer ext = db.queryForObject("select count(*) from jsh_material_extend where tenant_id=? and material_id=? " +
                "and coalesce(sku,'')=? and commodity_unit=? and delete_flag='0'", Integer.class,
                tenant, materialId, sku, retailUnit.trim());
        if (ext == null || ext == 0) throw error("零售单位、规格与商品档案不匹配");
        Timestamp effective;
        String timeText = input.getString("effectiveTime");
        if (timeText == null || timeText.trim().isEmpty()) {
            // 关闭毫秒并截断到秒，避免 MySQL DATETIME 四舍五入导致“立即生效价”落到下一秒而查不到
            effective = new Timestamp((System.currentTimeMillis() / 1000L) * 1000L);
        } else {
            try {
                effective = new Timestamp(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(timeText.trim()).getTime());
            } catch (Exception e) {
                throw error("生效时间格式应为 yyyy-MM-dd HH:mm:ss");
            }
        }
        int updated = db.update("update jsh_store_price set price=?,created_by=? where tenant_id=? and store_id=? " +
                        "and material_id=? and sku=? and retail_unit=? and effective_time=?",
                price, u.getId(), tenant, storeId, materialId, sku, retailUnit.trim(), effective);
        if (updated == 0) {
            db.update("insert into jsh_store_price(tenant_id,store_id,material_id,sku,retail_unit,price,effective_time,created_by) " +
                            "values(?,?,?,?,?,?,?,?)", tenant, storeId, materialId, sku, retailUnit.trim(), price, effective, u.getId());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public int resetPrice(JSONObject input) throws Exception {
        User u = currentUser();
        requireManage(u);
        long tenant = u.getTenantId();
        long storeId = input.getLongValue("storeId");
        long materialId = input.getLongValue("materialId");
        String sku = Objects.toString(input.getString("sku"), "").trim();
        String retailUnit = input.getString("retailUnit");
        if (storeId <= 0 || materialId <= 0 || retailUnit == null || retailUnit.trim().isEmpty()) {
            throw error("门店、商品和零售单位不能为空");
        }
        ensureStore(tenant, storeId);
        return db.update("delete from jsh_store_price where tenant_id=? and store_id=? and material_id=? and sku=? and retail_unit=?",
                tenant, storeId, materialId, sku, retailUnit.trim());
    }

    private void ensureStore(long tenant, long storeId) {
        Integer c = db.queryForObject("select count(*) from jsh_store where tenant_id=? and id=? and enabled=1", Integer.class, tenant, storeId);
        if (c == null || c == 0) throw error("门店不存在或已停用");
    }

    public List<Map<String, Object>> previewStores() throws Exception {
        long tenant = currentUser().getTenantId();
        return db.query("select id,code,name from jsh_store where tenant_id=? and enabled=1 order by id", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("code", rs.getString("code"));
            m.put("name", rs.getString("name"));
            return m;
        }, tenant);
    }

    /**
     * 按门店 + 商品 + SKU + 零售单位 + 时间取有效价；无门店价回退总部零售价（jsh_material_extend.commodity_decimal）。
     */
    public Map<String, Object> effectivePrice(long tenant, Long storeId, long materialId, String sku, String retailUnit,
                                              Timestamp at, BigDecimal hqPrice) {
        Map<String, Object> result = new LinkedHashMap<>();
        BigDecimal price = null;
        String source = "";
        String effectiveTime = null;
        if (storeId != null && storeId > 0) {
            List<Map<String, Object>> rows = db.query(
                    "select price,effective_time from jsh_store_price where tenant_id=? and store_id=? and material_id=? " +
                            "and sku=? and retail_unit=? and effective_time<=? order by effective_time desc,id desc limit 1",
                    (rs, i) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("price", rs.getBigDecimal("price"));
                        Timestamp t = rs.getTimestamp("effective_time");
                        m.put("time", t == null ? null : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(t));
                        return m;
                    }, tenant, storeId, materialId, Objects.toString(sku, ""), retailUnit, at == null ? new Timestamp(System.currentTimeMillis()) : at);
            if (!rows.isEmpty()) {
                price = (BigDecimal) rows.get(0).get("price");
                source = "STORE";
                effectiveTime = (String) rows.get(0).get("time");
            }
        }
        if (price == null && hqPrice != null) {
            price = hqPrice;
            source = "HQ";
        }
        result.put("price", price);
        result.put("source", source);
        result.put("effectiveTime", effectiveTime);
        return result;
    }

    // ------------------------------------------------------------------ 标签模板
    public List<Template> templates() throws Exception {
        long tenant = currentUser().getTenantId();
        ensureDefaultTemplates(tenant);
        return db.query("select id,code,name,width_mm,height_mm,fields,barcode_type,published,version from jsh_label_template " +
                "where tenant_id=? order by id", (rs, i) -> {
            Template t = new Template();
            t.id = rs.getLong("id");
            t.code = rs.getString("code");
            t.name = rs.getString("name");
            t.widthMm = rs.getBigDecimal("width_mm");
            t.heightMm = rs.getBigDecimal("height_mm");
            t.fields = rs.getString("fields");
            t.barcodeType = rs.getString("barcode_type");
            t.published = rs.getString("published");
            t.version = rs.getInt("version");
            return t;
        }, tenant);
    }

    private void ensureDefaultTemplates(long tenant) {
        Integer count = db.queryForObject("select count(*) from jsh_label_template where tenant_id=?", Integer.class, tenant);
        if (count != null && count > 0) return;
        String[][] defaults = {
                {"30x20", "30×20 常规标签", "30", "20"},
                {"40x30", "40×30 商品标签", "40", "30"},
                {"50x30", "50×30 宽版标签", "50", "30"}
        };
        for (String[] d : defaults) {
            db.update("insert into jsh_label_template(tenant_id,code,name,width_mm,height_mm,fields,barcode_type,published,version) " +
                            "values(?,?,?,?,?,?, 'CODE128', '1', 1)", tenant, d[0], d[1],
                    new BigDecimal(d[2]), new BigDecimal(d[3]), "name,spec,unit,barcode,price,store");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public List<Template> saveTemplate(JSONObject input) throws Exception {
        User u = currentUser();
        requireManage(u);
        long tenant = u.getTenantId();
        ensureDefaultTemplates(tenant);
        String code = Objects.toString(input.getString("code"), "").trim();
        String name = Objects.toString(input.getString("name"), "").trim();
        BigDecimal width = input.getBigDecimal("widthMm");
        BigDecimal height = input.getBigDecimal("heightMm");
        String barcodeType = Objects.toString(input.getString("barcodeType"), "CODE128").trim();
        if (!code.matches("[A-Za-z0-9_-]{1,40}")) throw error("模板编码须为1至40位字母、数字、下划线或短横线");
        if (name.isEmpty() || name.length() > 100) throw error("模板名称不能为空且不能超过100个字符");
        if (width == null || height == null || width.compareTo(new BigDecimal("10")) < 0 || height.compareTo(new BigDecimal("10")) < 0
                || width.compareTo(new BigDecimal("200")) > 0 || height.compareTo(new BigDecimal("200")) > 0) {
            throw error("模板宽高须在10至200毫米之间");
        }
        if (!"CODE128".equals(barcodeType) && !"EAN13".equals(barcodeType)) throw error("条码类型仅支持CODE128或EAN13");
        String fields;
        Object fieldsInput = input.get("fields");
        if (fieldsInput instanceof List) {
            List<String> picked = new ArrayList<>();
            for (Object f : (List<?>) fieldsInput) {
                String s = Objects.toString(f, "").trim();
                if (!TEMPLATE_FIELDS.contains(s)) throw error("不支持的模板字段：" + s);
                if (!picked.contains(s)) picked.add(s);
            }
            fields = String.join(",", picked);
        } else {
            fields = Objects.toString(input.getString("fields"), "").trim();
            if (fields.isEmpty()) fields = "name,spec,unit,barcode,price,store";
            for (String f : fields.split(",")) {
                if (!TEMPLATE_FIELDS.contains(f.trim())) throw error("不支持的模板字段：" + f);
            }
        }
        if (fields.isEmpty()) throw error("至少选择一个标签打印字段");
        Integer exists = db.queryForObject("select count(*) from jsh_label_template where tenant_id=? and code=?", Integer.class, tenant, code);
        if (exists != null && exists > 0) {
            db.update("update jsh_label_template set name=?,width_mm=?,height_mm=?,fields=?,barcode_type=?,published='1'," +
                            "version=version+1,updated_by=?,updated_at=NOW() where tenant_id=? and code=?",
                    name, width, height, fields, barcodeType, u.getId(), tenant, code);
        } else {
            db.update("insert into jsh_label_template(tenant_id,code,name,width_mm,height_mm,fields,barcode_type,published,version,updated_by) " +
                            "values(?,?,?,?,?,?,?,'1',1,?)", tenant, code, name, width, height, fields, barcodeType, u.getId());
        }
        return templates();
    }

    private Template findTemplate(long tenant, String code) {
        ensureDefaultTemplates(tenant);
        List<Template> list = db.query("select id,code,name,width_mm,height_mm,fields,barcode_type,published,version from jsh_label_template " +
                "where tenant_id=? and (? is null or code=?) order by id limit 1",
                (rs, i) -> {
                    Template t = new Template();
                    t.id = rs.getLong("id");
                    t.code = rs.getString("code");
                    t.name = rs.getString("name");
                    t.widthMm = rs.getBigDecimal("width_mm");
                    t.heightMm = rs.getBigDecimal("height_mm");
                    t.fields = rs.getString("fields");
                    t.barcodeType = rs.getString("barcode_type");
                    t.published = rs.getString("published");
                    t.version = rs.getInt("version");
                    return t;
                }, tenant, code == null || code.trim().isEmpty() ? null : code.trim(), code == null || code.trim().isEmpty() ? null : code.trim());
        if (list.isEmpty()) throw error("标签模板不存在");
        return list.get(0);
    }

    // ------------------------------------------------------------------ 标签预览/打印/历史
    private Map<String, Object> findBill(long tenant, Long billId, String number) {
        List<Map<String, Object>> list;
        if (billId != null && billId > 0) {
            list = db.query("select id,number,type,sub_type,status,oper_time from jsh_depot_head where tenant_id=? and delete_flag='0' and id=?",
                    (rs, i) -> billMap(rs), tenant, billId);
        } else if (number != null && !number.trim().isEmpty()) {
            list = db.query("select id,number,type,sub_type,status,oper_time from jsh_depot_head where tenant_id=? and delete_flag='0' and number=? " +
                    "order by id desc limit 1", (rs, i) -> billMap(rs), tenant, number.trim());
        } else {
            throw error("请输入采购入库单或调拨出库单的编号");
        }
        if (list.isEmpty()) throw error("单据不存在或无权访问");
        return list.get(0);
    }

    private Map<String, Object> billMap(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id"));
        m.put("number", rs.getString("number"));
        m.put("type", rs.getString("type"));
        m.put("subType", rs.getString("sub_type"));
        m.put("status", rs.getString("status"));
        Timestamp t = rs.getTimestamp("oper_time");
        m.put("operTime", t == null ? null : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(t));
        return m;
    }

    private Map<Long, String> storeByDepot(long tenant, List<Long> depotIds) {
        Map<Long, String> result = new HashMap<>();
        if (depotIds.isEmpty()) return result;
        StringJoiner in = new StringJoiner(",");
        for (Long id : depotIds) in.add("?");
        List<Object> args = new ArrayList<>();
        args.add(tenant);
        args.addAll(depotIds);
        db.query("select sd.depot_id,s.name,s.id store_id from jsh_store_depot sd join jsh_store s " +
                        "on s.tenant_id=sd.tenant_id and s.id=sd.store_id where sd.tenant_id=? and sd.depot_id in (" + in + ")",
                rs -> {
                    result.put(rs.getLong("depot_id"), rs.getLong("store_id") + "|" + rs.getString("name"));
                }, args.toArray());
        return result;
    }

    private BigDecimal unitFactor(long tenant, Long materialId, String retailUnit) {
        if (materialId == null) return null;
        List<Long> unitIds = db.queryForList("select unit_id from jsh_material where tenant_id=? and id=? and delete_flag='0'", Long.class, tenant, materialId);
        if (unitIds.isEmpty()) return null;
        Long unitId = unitIds.get(0);
        if (unitId == null) return BigDecimal.ONE;
        List<Map<String, Object>> units = db.query("select basic_unit,other_unit,other_unit_two,other_unit_three,ratio,ratio_two,ratio_three " +
                "from jsh_unit where tenant_id=? and id=? and delete_flag='0'", (rs, i) -> {
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("basic", rs.getString("basic_unit"));
            u.put("o1", rs.getString("other_unit"));
            u.put("o2", rs.getString("other_unit_two"));
            u.put("o3", rs.getString("other_unit_three"));
            u.put("r1", rs.getBigDecimal("ratio"));
            u.put("r2", rs.getBigDecimal("ratio_two"));
            u.put("r3", rs.getBigDecimal("ratio_three"));
            return u;
        }, tenant, unitId);
        if (units.isEmpty()) return BigDecimal.ONE;
        Map<String, Object> u = units.get(0);
        Map<String, BigDecimal> factors = new HashMap<>();
        String basic = (String) u.get("basic");
        if (basic != null && !basic.trim().isEmpty()) factors.put(basic.trim(), BigDecimal.ONE);
        String[] names = {(String) u.get("o1"), (String) u.get("o2"), (String) u.get("o3")};
        BigDecimal[] ratios = {(BigDecimal) u.get("r1"), (BigDecimal) u.get("r2"), (BigDecimal) u.get("r3")};
        for (int i = 0; i < 3; i++) {
            if (names[i] != null && !names[i].trim().isEmpty()) {
                if (ratios[i] == null || ratios[i].signum() <= 0) return null;
                factors.put(names[i].trim(), ratios[i]);
            }
        }
        if (factors.isEmpty()) return BigDecimal.ONE;
        BigDecimal f = factors.get(retailUnit);
        return f;
    }

    public Map<String, Object> preview(long tenant, Long billId, String number, String templateCode) throws Exception {
        Map<String, Object> bill = findBill(tenant, billId, number);
        String type = Objects.toString(bill.get("type"), "");
        String subType = Objects.toString(bill.get("subType"), "");
        if (!("入库".equals(type) && "采购".equals(subType)) && !("出库".equals(type) && "调拨".equals(subType))) {
            throw error("仅支持采购入库单或调拨出库单打印商品标签");
        }
        long id = ((Number) bill.get("id")).longValue();
        List<Map<String, Object>> items = db.query("select id,material_id,material_extend_id,sku,oper_number,basic_number,pack_ratio," +
                        "depot_id,another_depot_id,receive_depot_id,material_unit from jsh_depot_item where tenant_id=? and header_id=? and delete_flag='0' order by id",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("materialId", rs.getLong("material_id"));
                    long me = rs.getLong("material_extend_id");
                    m.put("materialExtendId", rs.wasNull() ? null : me);
                    m.put("sku", Objects.toString(rs.getString("sku"), ""));
                    m.put("operNumber", rs.getBigDecimal("oper_number"));
                    m.put("basicNumber", rs.getBigDecimal("basic_number"));
                    m.put("packRatio", rs.getBigDecimal("pack_ratio"));
                    long depot = rs.getLong("depot_id");
                    m.put("depotId", rs.wasNull() ? null : depot);
                    long another = rs.getLong("another_depot_id");
                    m.put("anotherDepotId", rs.wasNull() ? null : another);
                    long receive = rs.getLong("receive_depot_id");
                    m.put("receiveDepotId", rs.wasNull() ? null : receive);
                    return m;
                }, tenant, id);
        List<Long> depotIds = new ArrayList<>();
        for (Map<String, Object> item : items) {
            for (String key : new String[]{"receiveDepotId", "anotherDepotId", "depotId"}) {
                Object v = item.get(key);
                if (v != null && !depotIds.contains((Long) v)) depotIds.add((Long) v);
            }
        }
        Map<Long, String> storeMap = storeByDepot(tenant, depotIds);
        Timestamp asOf = new Timestamp(System.currentTimeMillis());
        List<LabelRow> rows = new ArrayList<>();
        int line = 0;
        for (Map<String, Object> item : items) {
            line++;
            LabelRow r = new LabelRow();
            r.itemId = ((Number) item.get("id")).longValue();
            r.materialId = ((Number) item.get("materialId")).longValue();
            r.sku = Objects.toString(item.get("sku"), "");
            r.storeId = null;
            r.storeName = null;
            for (String key : new String[]{"receiveDepotId", "anotherDepotId", "depotId"}) {
                Long depot = (Long) item.get(key);
                if (depot != null && storeMap.containsKey(depot)) {
                    String v = storeMap.get(depot);
                    r.storeId = Long.valueOf(v.substring(0, v.indexOf('|')));
                    r.storeName = v.substring(v.indexOf('|') + 1);
                    break;
                }
            }
            List<Map<String, Object>> materials = db.query("select name,standard,model,unit_id from jsh_material where tenant_id=? and id=? and delete_flag='0'",
                    (rs, i) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("name", rs.getString("name"));
                        m.put("standard", rs.getString("standard"));
                        m.put("model", rs.getString("model"));
                        return m;
                    }, tenant, r.materialId);
            if (!materials.isEmpty()) {
                Map<String, Object> m = materials.get(0);
                r.materialName = Objects.toString(m.get("name"), "");
                r.standard = Objects.toString(m.get("standard"), "");
                r.model = Objects.toString(m.get("model"), "");
            } else {
                r.materialName = "";
                r.standard = "";
                r.model = "";
                r.issues.add("商品档案缺失");
            }
            r.specText = ((r.standard == null ? "" : r.standard) + " " + (r.model == null ? "" : r.model)).trim();
            // 零售包装：优先 jsh_sku_usage.retail_id；无 SKU 方案时回退默认包装
            List<Map<String, Object>> retail = db.query("select e.id,e.bar_code,e.commodity_unit,e.commodity_decimal from jsh_sku_usage u " +
                            "join jsh_material_extend e on e.tenant_id=u.tenant_id and e.id=u.retail_id and e.delete_flag='0' " +
                            "where u.tenant_id=? and u.material_id=? and u.sku=? limit 1", (rs, i) -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("id", rs.getLong("id"));
                        m.put("barCode", rs.getString("bar_code"));
                        m.put("unit", rs.getString("commodity_unit"));
                        m.put("decimal", rs.getBigDecimal("commodity_decimal"));
                        return m;
                    }, tenant, r.materialId, r.sku);
            if (retail.isEmpty()) {
                Long extendId = (Long) item.get("materialExtendId");
                retail = db.query("select id,bar_code,commodity_unit,commodity_decimal from jsh_material_extend where tenant_id=? and material_id=? " +
                                "and delete_flag='0' and (? is null or id=?) and coalesce(sku,'')=? " +
                                "order by case when default_flag='1' then 0 else 1 end, id limit 1",
                        (rs, i) -> {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("id", rs.getLong("id"));
                            m.put("barCode", rs.getString("bar_code"));
                            m.put("unit", rs.getString("commodity_unit"));
                            m.put("decimal", rs.getBigDecimal("commodity_decimal"));
                            return m;
                        }, tenant, r.materialId, extendId, extendId, r.sku);
            }
            BigDecimal hqPrice = null;
            if (retail.isEmpty()) {
                r.issues.add("缺少零售包装档案");
            } else {
                Map<String, Object> re = retail.get(0);
                r.retailUnit = Objects.toString(re.get("unit"), "");
                r.barCode = Objects.toString(re.get("barCode"), "").trim();
                hqPrice = (BigDecimal) re.get("decimal");
                if (r.barCode.isEmpty()) r.issues.add("缺少条码");
                if (r.retailUnit.isEmpty()) r.issues.add("缺少零售单位");
            }
            if (r.retailUnit != null && !r.retailUnit.isEmpty()) {
                r.factor = unitFactor(tenant, r.materialId, r.retailUnit);
                if (r.factor == null || r.factor.signum() <= 0) {
                    r.issues.add("缺少换算关系");
                    r.factor = null;
                }
            }
            BigDecimal basicQty = (BigDecimal) item.get("basicNumber");
            if (basicQty == null) {
                BigDecimal oper = (BigDecimal) item.get("operNumber");
                BigDecimal ratio = (BigDecimal) item.get("packRatio");
                if (oper == null) oper = BigDecimal.ZERO;
                basicQty = oper.multiply(ratio == null ? BigDecimal.ONE : ratio);
            }
            r.basicQty = basicQty;
            if (r.factor != null && r.factor.signum() > 0) {
                BigDecimal cnt = basicQty.divide(r.factor, 0, RoundingMode.CEILING);
                if (cnt.compareTo(new BigDecimal(Integer.MAX_VALUE)) > 0) {
                    r.issues.add("折算张数过大");
                    r.defaultCount = 0;
                } else {
                    r.defaultCount = Math.max(0, cnt.intValueExact());
                }
            }
            Map<String, Object> price = effectivePrice(tenant, r.storeId, r.materialId, r.sku, r.retailUnit, asOf, hqPrice);
            r.price = (BigDecimal) price.get("price");
            r.priceSource = (String) price.get("source");
            r.effectiveTime = (String) price.get("effectiveTime");
            if (r.price == null || r.price.signum() <= 0) r.issues.add("缺少售价");
            r.count = r.defaultCount;
            rows.add(r);
        }
        Template template = findTemplate(tenant, templateCode);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bill", bill);
        result.put("rows", rows);
        result.put("templates", templates());
        result.put("template", template);
        result.put("defaultTemplateCode", template.code);
        return result;
    }

    public Map<String, Object> previewForCurrentUser(Long billId, String number, String templateCode) throws Exception {
        return preview(currentUser().getTenantId(), billId, number, templateCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> print(JSONObject input) throws Exception {
        User u = currentUser();
        long tenant = u.getTenantId();
        long billId = input.getLongValue("billId");
        String number = input.getString("number");
        String templateCode = input.getString("templateCode");
        Template template = findTemplate(tenant, templateCode);
        Map<String, Object> preview = preview(tenant, billId > 0 ? billId : null, number, template.code);
        @SuppressWarnings("unchecked")
        Map<String, Object> bill = (Map<String, Object>) preview.get("bill");
        @SuppressWarnings("unchecked")
        List<LabelRow> rows = (List<LabelRow>) preview.get("rows");
        Map<Long, Integer> requested = new HashMap<>();
        JSONArray counts = input.getJSONArray("rows");
        if (counts != null) {
            for (int i = 0; i < counts.size(); i++) {
                JSONObject row = counts.getJSONObject(i);
                long itemId = row.getLongValue("itemId");
                Object raw = row.get("count");
                int count;
                if (raw == null) count = -1;
                else if (raw instanceof Number) {
                    Number n = (Number) raw;
                    double d = n.doubleValue();
                    if (d != Math.rint(d)) throw error("打印张数不能为小数");
                    if (d < 0 || d > 200000) throw error("打印张数不能为负数且单行不能超过200000");
                    count = (int) d;
                } else {
                    String s = raw.toString().trim();
                    if (!s.matches("\\d{1,6}")) throw error("打印张数不能为负数或小数");
                    count = Integer.parseInt(s);
                }
                if (count < 0) throw error("打印张数不能为负数或小数");
                requested.put(itemId, count);
            }
        }
        long total = 0;
        for (LabelRow r : rows) {
            int count = counts == null ? r.defaultCount : (requested.containsKey(r.itemId) ? requested.get(r.itemId) : 0);
            r.count = count;
            total += count;
        }
        if (total > 50000) throw error("单次打印总张数不能超过50000张，请分批打印");
        List<Map<String, Object>> labels = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        int line = 0;
        for (LabelRow r : rows) {
            line++;
            if (r.count == 0) continue;
            if (!r.issues.isEmpty()) {
                throw error("第" + line + "行[" + r.materialName + "]：" + String.join("、", r.issues));
            }
            if (r.count != r.defaultCount) {
                Map<String, Object> w = new LinkedHashMap<>();
                w.put("itemId", r.itemId);
                w.put("materialName", r.materialName);
                w.put("defaultCount", r.defaultCount);
                w.put("count", r.count);
                w.put("message", "打印张数(" + r.count + ")与默认折算张数(" + r.defaultCount + ")不一致");
                warnings.add(w);
            }
            db.update("insert into jsh_label_print(tenant_id,bill_id,bill_number,store_id,item_id,material_id,sku,retail_unit,barcode," +
                            "quantity,label_count,price,price_source,template_code,template_version,operator_id,operator_name) " +
                            "values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    tenant, ((Number) bill.get("id")).longValue(), bill.get("number"), r.storeId, r.itemId, r.materialId, r.sku,
                    r.retailUnit, r.barCode, r.basicQty, r.count, r.price, r.priceSource, template.code, template.version, u.getId(), u.getUsername());
            Map<String, Object> label = new LinkedHashMap<>();
            label.put("itemId", r.itemId);
            label.put("materialName", r.materialName);
            label.put("standard", r.standard);
            label.put("model", r.model);
            label.put("specText", r.specText);
            label.put("sku", r.sku);
            label.put("retailUnit", r.retailUnit);
            label.put("barCode", r.barCode);
            label.put("count", r.count);
            label.put("defaultCount", r.defaultCount);
            label.put("price", r.price);
            label.put("priceSource", r.priceSource);
            label.put("storeName", r.storeName);
            label.put("effectiveTime", r.effectiveTime);
            labels.add(label);
        }
        if (labels.isEmpty()) throw error("没有可打印的标签，请检查打印张数是否全部为0");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bill", bill);
        result.put("template", template);
        result.put("labels", labels);
        result.put("warnings", warnings);
        result.put("printedAt", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        result.put("total", total);
        return result;
    }

    public List<Map<String, Object>> history(long billId) throws Exception {
        User u = currentUser();
        long tenant = u.getTenantId();
        Map<String, Object> bill = findBill(tenant, billId, null);
        return db.query("select p.id,p.bill_id,p.bill_number,p.store_id,s.name store_name,p.item_id,p.material_id,m.name material_name," +
                        "p.sku,p.retail_unit,p.barcode,p.quantity,p.label_count,p.price,p.price_source,p.template_code,p.template_version," +
                        "p.operator_id,p.operator_name,p.printed_at from jsh_label_print p " +
                        "left join jsh_store s on s.tenant_id=p.tenant_id and s.id=p.store_id " +
                        "left join jsh_material m on m.tenant_id=p.tenant_id and m.id=p.material_id " +
                        "where p.tenant_id=? and p.bill_id=? order by p.id desc limit 500", (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("billId", rs.getLong("bill_id"));
                    m.put("billNumber", rs.getString("bill_number"));
                    m.put("storeId", rs.getObject("store_id"));
                    m.put("storeName", rs.getString("store_name"));
                    m.put("itemId", rs.getLong("item_id"));
                    m.put("materialId", rs.getLong("material_id"));
                    m.put("materialName", rs.getString("material_name"));
                    m.put("sku", rs.getString("sku"));
                    m.put("retailUnit", rs.getString("retail_unit"));
                    m.put("barcode", rs.getString("barcode"));
                    m.put("quantity", rs.getBigDecimal("quantity"));
                    m.put("labelCount", rs.getInt("label_count"));
                    m.put("price", rs.getBigDecimal("price"));
                    m.put("priceSource", rs.getString("price_source"));
                    m.put("templateCode", rs.getString("template_code"));
                    m.put("templateVersion", rs.getInt("template_version"));
                    m.put("operatorId", rs.getObject("operator_id"));
                    m.put("operatorName", rs.getString("operator_name"));
                    Timestamp t = rs.getTimestamp("printed_at");
                    m.put("printedAt", t == null ? null : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(t));
                    return m;
                }, tenant, ((Number) bill.get("id")).longValue());
    }
}

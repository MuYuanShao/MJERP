package com.jsh.erp.service;

import com.jsh.erp.datasource.entities.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static com.jsh.erp.service.SkuUnits.error;

@Service
public class CodeRuleService {
    private final JdbcTemplate db;
    private final UserService users;
    private static final Map<String,String> PREFIXES = new LinkedHashMap<>();
    static {
        PREFIXES.put("PRODUCT","SP");
        PREFIXES.put("SKU","SKU");
        PREFIXES.put("BARCODE","MJ");
        PREFIXES.put("STORE","MD");
        PREFIXES.put("DEPOT","CK");
        PREFIXES.put("SUPPLIER","GYS");
        PREFIXES.put("BILL","");
        PREFIXES.put("FINANCE","");
    }

    public static class Rule {
        public String kind;
        public String prefix;
        public String period;
        public String dateFormat;
        public int width;
    }

    public CodeRuleService(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    public long tenant(boolean manage) throws Exception {
        User user = users.getCurrentUser();
        JobAccess.require(user != null && user.getTenantId() != null && user.getTenantId() > 0);
        if (manage) JobAccess.require(user.getId().equals(user.getTenantId()) ||
                JobAccess.current() != null && JobAccess.current().rights.contains("ADMIN"));
        return user.getTenantId();
    }

    private Rule rule(long tenant, String kind) {
        if (!PREFIXES.containsKey(kind)) throw error("编码对象无效");
        Rule r = new Rule();
        r.kind = kind;
        r.prefix = PREFIXES.get(kind);
        r.period = "CONTINUE";
        r.dateFormat = "NONE";
        r.width = 8;
        db.query("select * from jsh_code_rule where tenant_id=? and kind=?", rs -> {
            r.prefix = rs.getString("prefix");
            r.period = rs.getString("period_kind");
            r.width = rs.getInt("width_num");
            r.dateFormat = rs.getString("date_format_key");
        }, tenant, kind);
        return r;
    }

    public List<Rule> rules() throws Exception {
        long tenant = tenant(true);
        List<Rule> list = new ArrayList<>();
        for (String kind : PREFIXES.keySet()) list.add(rule(tenant,kind));
        return list;
    }

    private static String date(String period, LocalDate day) {
        switch (period) {
            case "DAY": return day.format(DateTimeFormatter.BASIC_ISO_DATE);
            case "MONTH": return day.format(DateTimeFormatter.ofPattern("yyyyMM"));
            case "YEAR": return day.format(DateTimeFormatter.ofPattern("yyyy"));
            case "NONE": case "CONTINUE": return "";
            default: throw error("日期规则无效");
        }
    }

    public void save(Rule r) throws Exception {
        long tenant = tenant(true);
        List<String> levels = Arrays.asList("YEAR","MONTH","DAY");
        if (!PREFIXES.containsKey(r.kind) || r.prefix == null || !r.prefix.matches("[A-Za-z0-9_-]{0,12}")
                || r.width < 4 || r.width > 15 || !("NONE".equals(r.dateFormat) || levels.contains(r.dateFormat))
                || !("CONTINUE".equals(r.period) || levels.contains(r.period) && levels.indexOf(r.period) <= levels.indexOf(r.dateFormat)))
            throw error("前缀仅限字母数字及 - _，流水4至15位，重置周期必须包含在日期段中");
        db.update("insert into jsh_code_rule(tenant_id,kind,prefix,period_kind,width_num,date_format_key) values(?,?,?,?,?,?) " +
                "on duplicate key update prefix=?,period_kind=?,width_num=?,date_format_key=?",
                tenant,r.kind,r.prefix,r.period,r.width,r.dateFormat,r.prefix,r.period,r.width,r.dateFormat);
    }

    private boolean used(long tenant, String kind, String code) {
        String table, column;
        switch (kind) {
            case "BARCODE": table="jsh_sku_barcode"; column="code"; break;
            case "BILL": table="jsh_depot_head"; column="number"; break;
            case "FINANCE": table="jsh_account_head"; column="bill_no"; break;
            case "STORE": table="jsh_store"; column="code"; break;
            default:
                return db.queryForObject("select count(*) from jsh_master_code where tenant_id=? and kind=? and code=?",
                        Integer.class,tenant,kind,code)>0;
        }
        return db.queryForObject("select count(*) from "+table+" where tenant_id=? and "+column+"=?",
                Integer.class,tenant,code)>0;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> allocate(String kind, String type, int count) throws Exception {
        long tenant = tenant(false);
        if (count < 1 || count > 500) throw error("每次发码数量须为1至500");
        String doc = "BILL".equals(kind) || "FINANCE".equals(kind) ? type : "";
        if (doc == null || !doc.matches("[A-Za-z0-9_-]{0,12}")) throw error("单据前缀无效");
        Rule r = rule(tenant,kind);
        LocalDate now = LocalDate.now();
        String key = r.period + date(r.period,now);
        String stem = doc + r.prefix + date(r.dateFormat, now);
        db.update("insert into jsh_code_counter(tenant_id,kind,period_key,current_seq) values(?,?,?,0) " +
                "on duplicate key update current_seq=current_seq",tenant,kind,key);
        long n = db.queryForObject("select current_seq from jsh_code_counter where tenant_id=? and kind=? and period_key=? for update",
                Long.class,tenant,kind,key);
        List<String> result = new ArrayList<>();
        for (int attempt = 0; result.size() < count; attempt++) {
            if (attempt >= count + 5000) throw error("连续编码冲突，请更换前缀");
            String digits = String.format(Locale.ROOT, "%0"+r.width+"d", ++n);
            if (digits.length()>r.width) throw error("流水号已满，请扩展编码位数");
            String value = stem + digits;
            if (used(tenant, kind, value) || !db.queryForList(
                    "select code from jsh_code_issue where tenant_id=? and kind=? and code=? for update",
                    String.class, tenant,kind,value).isEmpty()) continue;
            db.update("insert into jsh_code_issue(tenant_id,kind,code) values(?,?,?)",tenant,kind,value);
            result.add(value);
        }
        db.update("update jsh_code_counter set current_seq=? where tenant_id=? and kind=? and period_key=?",n,tenant,kind,key);
        return result;
    }

    private String source(String kind) {
        switch (kind) {
            case "PRODUCT": return "select id,name from jsh_material where tenant_id=? and delete_flag='0'";
            case "SKU": return "select min(id) as id,concat(material_id,' / ',coalesce(nullif(min(coalesce(sku,'')),''),'默认规格')) as name " +
                    "from jsh_material_extend where tenant_id=? and delete_flag='0' group by material_id,coalesce(sku,'')";
            case "DEPOT": return "select id,name from jsh_depot where tenant_id=? and delete_flag='0'";
            case "SUPPLIER": return "select id,supplier as name from jsh_supplier where tenant_id=? and type='供应商' and delete_flag='0'";
            default: throw error("不支持该档案类型");
        }
    }

    public List<Map<String,Object>> objects(String kind) throws Exception {
        long t = tenant(true);
        return db.queryForList("select o.id,o.name,c.code from ("+source(kind)+") o left join jsh_master_code c " +
                "on c.tenant_id=? and c.kind=? and c.object_id=o.id order by o.id",t,t,kind);
    }

    @Transactional(rollbackFor = Exception.class)
    public void assign(String kind, Long id, String code) throws Exception {
        long tenant = tenant(true);
        if (db.queryForObject("select count(*) from ("+source(kind)+") o where o.id=?", Integer.class,tenant,id)!=1)
            throw error("档案不存在或已停用");
        if (code == null || code.trim().isEmpty()) code = allocate(kind,"",1).get(0);
        if (!code.matches("[A-Za-z0-9_-]{1,40}")) throw error("手工编码须为1至40位字母、数字、下划线或短横线");
        db.update("insert into jsh_master_code(tenant_id,kind,object_id,code) values(?,?,?,?)",tenant,kind,id,code);
    }
}

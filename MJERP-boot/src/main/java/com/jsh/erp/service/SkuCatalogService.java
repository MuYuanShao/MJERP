package com.jsh.erp.service;

import com.jsh.erp.datasource.entities.Unit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.math.BigDecimal;
import java.util.stream.Collectors;

import static com.jsh.erp.service.SkuUnits.error;

@Service
public class SkuCatalogService {
    private final JdbcTemplate db;
    private final CodeRuleService rules;
    private final UnitService units;

    public SkuCatalogService(JdbcTemplate db, CodeRuleService rules, UnitService units) {
        this.db = db;
        this.rules = rules;
        this.units = units;
    }

    public static class Packaging {
        public long id;
        public String sku, unit, code;
        public BigDecimal factor;
        public boolean purchase, retail, count;
        public List<String> aliases = new ArrayList<>();
    }

    public static class Settings {
        public long materialId;
        public List<Packaging> rows;
    }

    public List<Packaging> list(long materialId) throws Exception {
        long tenant = rules.tenant(false);
        List<Long> unitIds = db.queryForList("select unit_id from jsh_material where tenant_id=? and id=? and delete_flag='0'",
                Long.class,tenant,materialId);
        if (unitIds.isEmpty()) throw error("商品不存在");
        Unit u = unitIds.get(0) == null ? null : units.getUnit(unitIds.get(0));
        Map<String,BigDecimal> factors = u == null ? Collections.emptyMap() : SkuUnits.factors(u);
        List<Packaging> rows = db.query("select e.id,e.bar_code,e.sku,e.commodity_unit,p.purchase_id,p.retail_id,p.count_id " +
                "from jsh_material_extend e left join jsh_sku_usage p on p.tenant_id=e.tenant_id and p.material_id=e.material_id " +
                "and p.sku=coalesce(e.sku,'') where e.tenant_id=? and e.material_id=? and e.delete_flag='0' order by e.sku,e.id",
                (rs,i) -> {
                    Packaging p = new Packaging();
                    p.id = rs.getLong("id");
                    p.code = rs.getString("bar_code");
                    p.sku = Objects.toString(rs.getString("sku"), "");
                    p.unit = rs.getString("commodity_unit");
                    p.factor = u == null ? BigDecimal.ONE : factors.get(p.unit);
                    if (p.factor == null) throw error("商品包装单位已失效，请先更正单位档案");
                    p.purchase = p.id == rs.getLong("purchase_id");
                    p.retail = p.id == rs.getLong("retail_id");
                    p.count = p.id == rs.getLong("count_id");
                    return p;
                },tenant,materialId);
        Map<Long,Packaging> index = rows.stream().collect(Collectors.toMap(p -> p.id, p -> p));
        db.query("select b.code,b.extend_id from jsh_sku_barcode b join jsh_material_extend e " +
                "on e.tenant_id=b.tenant_id and e.id=b.extend_id where b.tenant_id=? and e.material_id=? and b.is_alias=true",
                rs -> { Packaging p=index.get(rs.getLong("extend_id")); if (p!=null) p.aliases.add(rs.getString("code")); },
                tenant,materialId);
        for (List<Packaging> group : rows.stream().collect(Collectors.groupingBy(p -> p.sku)).values()) {
            Packaging basic = group.stream().filter(p -> u == null || p.unit.equals(u.getBasicUnit())).findFirst().orElse(group.get(0));
            if (group.stream().noneMatch(p -> p.retail)) basic.retail=true;
            if (group.stream().noneMatch(p -> p.count)) basic.count=true;
            if (group.stream().noneMatch(p -> p.purchase))
                Collections.max(group,Comparator.comparing(p -> p.factor)).purchase=true;
        }
        return rows;
    }

    @Transactional(rollbackFor = Exception.class)
    public void configure(Settings input) throws Exception {
        long tenant = rules.tenant(true);
        if (input.rows == null || input.rows.isEmpty()) throw error("未选择商品包装");
        db.queryForList("select id from jsh_material where tenant_id=? and id=? for update",Long.class,tenant,input.materialId);
        List<Packaging> current = list(input.materialId);
        Map<Long,Packaging> incoming = new HashMap<>();
        for (Packaging p : input.rows) incoming.put(p.id,p);
        if (incoming.size()!=current.size() || input.rows.size()!=current.size()) throw error("商品包装已变化，请刷新");
        for (Packaging p : current) {
            Packaging in = incoming.get(p.id);
            if (in==null || !Objects.equals(in.code,p.code) || !Objects.equals(in.unit,p.unit) || !Objects.equals(in.sku,p.sku))
                throw error("商品包装已变化，请刷新");
            db.update("delete from jsh_sku_barcode where tenant_id=? and extend_id=? and is_alias=true",tenant,p.id);
        }
        for (Packaging p : input.rows) {
            if (p.aliases == null) continue;
            for (String alias : p.aliases) {
                if (alias==null || !alias.matches("[^,\\s]{4,40}")) throw error("辅助条码须为4至40位且不能包含空格和逗号");
                db.update("insert into jsh_sku_barcode(tenant_id,code,extend_id,is_alias) values(?,?,?,true)",tenant,alias,p.id);
            }
        }
        for (Map.Entry<String,List<Packaging>> entry : input.rows.stream().collect(Collectors.groupingBy(p -> p.sku)).entrySet()) {
            List<Packaging> g = entry.getValue();
            long buy = exactlyOne(g.stream().filter(p -> p.purchase).collect(Collectors.toList()));
            long sale = exactlyOne(g.stream().filter(p -> p.retail).collect(Collectors.toList()));
            long check = exactlyOne(g.stream().filter(p -> p.count).collect(Collectors.toList()));
            db.update("insert into jsh_sku_usage(tenant_id,material_id,sku,purchase_id,retail_id,count_id) values(?,?,?,?,?,?) " +
                    "on duplicate key update purchase_id=?,retail_id=?,count_id=?",tenant,input.materialId,entry.getKey(),buy,sale,check,buy,sale,check);
        }
    }

    private long exactlyOne(List<Packaging> selected) {
        if (selected.size()!=1) throw error("每个规格必须各选一个采购、零售及盘点单位");
        return selected.get(0).id;
    }

    public void attachRetail(com.jsh.erp.datasource.entities.MaterialVo4Unit material) throws Exception {
        List<Packaging> rows = list(material.getId());
        Packaging scanned = null;
        Packaging retail = null;
        for (Packaging row : rows) {
            if (!row.sku.equals(Objects.toString(material.getSku(),""))) continue;
            if (row.id == material.getMeId()) scanned = row;
            if (row.retail) retail = row;
        }
        if (retail != null && scanned != null) {
            material.setRetailBarCode(retail.code);
            material.setRetailUnit(retail.unit);
            material.setRetailQuantity(scanned.factor.divide(retail.factor, 8, java.math.RoundingMode.HALF_UP));
        }
    }

    public String canonical(long tenant, String code) {
        if (code==null || code.isEmpty()) return code;
        List<String> result=db.queryForList("select e.bar_code from jsh_sku_barcode b join jsh_material_extend e " +
                "on e.tenant_id=b.tenant_id and e.id=b.extend_id where b.tenant_id=? and b.code=? and e.delete_flag='0'",
                String.class,tenant,code.trim());
        return result.isEmpty()?code:result.get(0);
    }
}

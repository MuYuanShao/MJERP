package com.jsh.erp.service;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.Unit;
import com.jsh.erp.datasource.entities.DepotItem;
import com.jsh.erp.exception.BusinessRunTimeException;

import java.math.BigDecimal;
import java.util.*;

public final class SkuUnits {
    private SkuUnits() {}

    // Persist one exact ratio to the base unit for each packaging level.
    public static void normalize(Unit u, boolean chained) {
        if (u.getRatio() == null || u.getOtherUnit() == null || u.getOtherUnit().trim().isEmpty()
                || (u.getRatioThree() != null && u.getRatioTwo() == null)) throw error("请按顺序填写包装单位及换算率");
        if (chained && u.getRatioTwo()!=null) {
            u.setRatioTwo(u.getRatioTwo().multiply(u.getRatio()));
            if (u.getRatioThree()!=null) u.setRatioThree(u.getRatioThree().multiply(u.getRatioTwo()));
        }
        for (BigDecimal factor : factors(u).values()) {
            if (factor.stripTrailingZeros().scale() > 3 || factor.precision()-factor.scale()>21)
                throw error("换算率超过当前单位表精度，请核实包装比例");
        }
    }

    public static Map<String,BigDecimal> factors(Unit u) {
        Map<String,BigDecimal> map = new LinkedHashMap<>();
        add(map, u.getBasicUnit(), BigDecimal.ONE);
        add(map, u.getOtherUnit(), u.getRatio());
        add(map, u.getOtherUnitTwo(), u.getRatioTwo());
        add(map, u.getOtherUnitThree(), u.getRatioThree());
        if (map.size() < 2) throw error("多单位须配置基本单位和至少一个包装单位");
        return map;
    }

    private static void add(Map<String,BigDecimal> map, String label, BigDecimal factor) {
        if (label == null || label.trim().isEmpty()) {
            if (map.isEmpty() || factor != null && factor.signum() != 0) throw error("单位名称缺失");
            return;
        }
        if (factor == null || factor.signum() <= 0 || map.put(label.trim(), factor) != null)
            throw error("单位不能重复，换算比例必须大于零");
    }

    public static BigDecimal basic(Unit u, String actual, String expected, BigDecimal quantity) {
        if (expected == null || !expected.equals(actual)) throw error("条码与包装单位不匹配");
        if (u.getBasicUnit() == null) return quantity;
        BigDecimal factor = factors(u).get(actual);
        if (factor == null) throw error("未找到有效的单位换算关系");
        BigDecimal total = factor.multiply(quantity);
        if (total.stripTrailingZeros().scale() > 6) throw error("折算后的基础数量超出六位小数精度");
        return total;
    }

    public static BigDecimal accumulate(Map<List<Object>,BigDecimal> totals, DepotItem item) {
        List<Object> key = Arrays.asList(item.getDepotId(),item.getMaterialId(),
                Objects.toString(item.getSku(),""),Objects.toString(item.getBatchNumber(),""));
        return totals.merge(key, item.getBasicNumber()==null?BigDecimal.ZERO:item.getBasicNumber(), BigDecimal::add);
    }

    public static void validate(JSONArray rows, Unit u, String single) {
        if (rows == null || rows.isEmpty()) throw error("请填写商品条码");
        Set<String> codes = new HashSet<>();
        Map<String,Set<String>> groups = new HashMap<>();
        Set<String> required = u == null ? Collections.singleton(single) : factors(u).keySet();
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String code = row.getString("barCode");
            String sku = row.getString("sku");
            sku = sku == null ? "" : sku.trim();
            String unit = row.getString("commodityUnit");
            if (code == null || !code.matches("[^,\\s]{4,40}") || !codes.add(code.toUpperCase(Locale.ROOT)))
                throw error("商品条码须为4至40位，不含空格和逗号且不能重复");
            if (!required.contains(unit) || sku.length() > 50) throw error("规格或包装单位与商品档案不匹配");
            row.put("sku", sku);
            if (!groups.computeIfAbsent(sku.toLowerCase(Locale.ROOT), k -> new HashSet<>()).add(unit))
                throw error("同规格同单位请在包装管理中添加辅助条码");
        }
        if (groups.size() > 1 && groups.containsKey("")) throw error("多规格商品不能包含无规格行");
        for (Set<String> units : groups.values()) {
            if (!units.equals(required)) throw error("每个规格都需要完整的包装单位条码");
        }
    }

    public static BusinessRunTimeException error(String reason) {
        return new BusinessRunTimeException(400, reason);
    }
}

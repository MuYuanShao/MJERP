package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.util.*;

/**
 * REQ-013: independent moving weighted average cost per store and SKU.
 * All warehouses bound to one store share a cost bucket. Warehouses that are not
 * bound to any store keep an independent bucket per warehouse (for example the HQ
 * physical / accounting warehouses).
 *
 * The bucket ledger is rebuilt from jsh_material_initial_stock and posted stock
 * movements (purchase-in, sale/retail stock-out, returns, transfers, assembly and
 * stock-check replay). Normal stock-out is valued at the moving average at that
 * moment; transfers in are valued at the original transfer cost (line amount).
 * Cost changes are stored in jsh_store_sku_cost keyed by tenant + scope + material
 * + SKU so that different SKUs of one material never pollute each other.
 */
@Service
public class StoreSkuCostService {
    private static final String SCOPE_STORE_PREFIX = "S:";
    private static final String SCOPE_DEPOT_PREFIX = "D:";

    private final JdbcTemplate db;
    private final SystemConfigService config;

    public StoreSkuCostService(JdbcTemplate db, SystemConfigService config) {
        this.db = db;
        this.config = config;
    }

    /** Tenant level switch for the store direct-purchase flow (default off). */
    public boolean isEnabled(long tenantId) {
        if (tenantId <= 0 || config == null) return false;
        try {
            return config.getStorePurchaseFlag();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean forceApproval() {
        if (config == null) return false;
        try {
            return config.getForceApprovalFlag();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Recompute store/depot + SKU moving weighted average for the given material
     * on the buckets that contain the affected depots.
     */
    public void recompute(long tenantId, long materialId, Collection<Long> depotIds) {
        if (tenantId <= 0 || materialId <= 0 || depotIds == null || depotIds.isEmpty()) return;
        Map<Long, Long> depotStore = new LinkedHashMap<>();
        try {
            List<Map<String, Object>> bindings = db.queryForList(
                    "select depot_id,store_id from jsh_store_depot where tenant_id=?", tenantId);
            for (Map<String, Object> b : bindings) {
                Long depotId = toLong(b.get("depot_id"));
                Long storeId = toLong(b.get("store_id"));
                if (depotId != null && storeId != null) depotStore.put(depotId, storeId);
            }
        } catch (Exception missingStoreTables) {
            // pre-001 databases have no store binding tables: fall back to depot buckets
        }

        // scope -> all depots sharing the cost (whole store for bound depots, else one depot)
        Map<String, Set<Long>> buckets = new LinkedHashMap<>();
        for (Long depotId : new LinkedHashSet<>(depotIds)) {
            if (depotId == null) continue;
            Long storeId = depotStore.get(depotId);
            String scope;
            if (storeId != null) {
                scope = SCOPE_STORE_PREFIX + storeId;
                Set<Long> depots = buckets.get(scope);
                if (depots == null) {
                    depots = new LinkedHashSet<>();
                    List<Map<String, Object>> all = db.queryForList(
                            "select depot_id from jsh_store_depot where tenant_id=? and store_id=?",
                            tenantId, storeId);
                    for (Map<String, Object> r : all) {
                        Long d = toLong(r.get("depot_id"));
                        if (d != null) depots.add(d);
                    }
                    buckets.put(scope, depots);
                }
                depots.add(depotId);
            } else {
                scope = SCOPE_DEPOT_PREFIX + depotId;
                Set<Long> depots = buckets.get(scope);
                if (depots == null) {
                    depots = new LinkedHashSet<>();
                    buckets.put(scope, depots);
                }
                depots.add(depotId);
            }
        }

        boolean forceApproval = forceApproval();
        for (Map.Entry<String, Set<Long>> bucket : buckets.entrySet()) {
            recomputeBucket(tenantId, materialId, bucket.getKey(), bucket.getValue(), forceApproval);
        }
    }

    private void recomputeBucket(long tenantId, long materialId, String scope,
                                 Set<Long> depots, boolean forceApproval) {
        if (depots == null || depots.isEmpty()) return;
        String in = placeholders(depots.size());
        List<Object> args = new ArrayList<>();
        // ledger rows affecting this bucket: source depot in bucket, or target depot in bucket
        StringBuilder sql = new StringBuilder();
        sql.append("select dh.oper_time, dh.id as head_id, dh.type, dh.sub_type, di.id as item_id, ")
                .append("di.depot_id, di.another_depot_id, ")
                .append("coalesce(nullif(trim(di.sku),''), ifnull(me.sku,''), '') as sku, ")
                .append("di.basic_number, di.oper_number, di.pack_ratio, di.unit_price, di.all_price, di.material_type ")
                .append("from jsh_depot_head dh join jsh_depot_item di on di.header_id=dh.id ")
                .append("left join jsh_material_extend me on me.id=di.material_extend_id ")
                .append("where dh.tenant_id=? and di.material_id=? ")
                .append("and ifnull(dh.delete_flag,'0')!='1' and ifnull(di.delete_flag,'0')!='1' ")
                .append("and (dh.type!='其它' or dh.sub_type in ('组装单','拆卸单','盘点复盘')) ")
                .append("and (ifnull(dh.store_receipt_flag,'0')!='1' or dh.status in ('1','2','3')) ");
        args.add(tenantId);
        args.add(materialId);
        if (forceApproval) {
            sql.append("and dh.status in ('1','2','3') ");
        }
        sql.append("and ((dh.type in ('入库','出库') and (di.depot_id in (").append(in)
                .append(") or di.another_depot_id in (").append(in).append("))) ")
                .append("or (dh.type='其它' and (di.depot_id in (").append(in)
                .append(") or di.another_depot_id in (").append(in).append(")))) ")
                .append("order by dh.oper_time asc, dh.id asc, di.id asc");
        args.addAll(depots);
        args.addAll(depots);
        args.addAll(depots);
        args.addAll(depots);
        List<Map<String, Object>> moves;
        try {
            moves = db.queryForList(sql.toString(), args.toArray());
        } catch (Exception e) {
            // do not hide a broken ledger query: a silent zero-cost recompute would corrupt stock value
            throw new IllegalStateException("门店+SKU成本重算失败：" + e.getMessage(), e);
        }

        // initial stock of the depots in this bucket
        BigDecimal initialQty = BigDecimal.ZERO;
        List<Object> initArgs = new ArrayList<>();
        initArgs.add(materialId);
        initArgs.addAll(depots);
        initArgs.add(tenantId);
        List<Map<String, Object>> initRows = db.queryForList(
                "select depot_id,sum(ifnull(number,0)) as qty from jsh_material_initial_stock " +
                        "where material_id=? and depot_id in (" + in + ") " +
                        "and ifnull(delete_flag,'0')!='1' and (tenant_id=? or tenant_id is null) group by depot_id",
                initArgs.toArray());
        Map<Long, BigDecimal> initialByDepot = new LinkedHashMap<>();
        for (Map<String, Object> r : initRows) {
            Long d = toLong(r.get("depot_id"));
            BigDecimal q = toBigDecimal(r.get("qty"));
            if (d != null && q != null) {
                initialByDepot.put(d, q);
                initialQty = initialQty.add(q);
            }
        }

        // opening unit price from existing current stock (legacy fallback)
        BigDecimal openingPrice = BigDecimal.ZERO;
        List<Object> priceArgs = new ArrayList<>();
        priceArgs.add(tenantId);
        priceArgs.add(materialId);
        priceArgs.addAll(depots);
        List<Map<String, Object>> priceRows = db.queryForList(
                "select current_unit_price from jsh_material_current_stock where tenant_id=? and material_id=? " +
                        "and depot_id in (" + in + ") and ifnull(delete_flag,'0')!='1' order by id desc",
                priceArgs.toArray());
        for (Map<String, Object> r : priceRows) {
            BigDecimal p = toBigDecimal(r.get("current_unit_price"));
            if (p != null && p.signum() > 0) {
                openingPrice = p;
                break;
            }
        }

        // distinct SKUs present in this bucket for the material
        Set<String> skus = new LinkedHashSet<>();
        for (Map<String, Object> m : moves) {
            skus.add(nvlStr(m.get("sku")));
        }
        if (initialQty.signum() != 0) {
            if (skus.isEmpty()) {
                skus.add("");
            } else if (!skus.contains("") && skus.size() > 1) {
                skus.add("");
            }
        }
        if (skus.isEmpty()) skus.add("");
        String initialSku;
        if (skus.size() == 1) {
            initialSku = skus.iterator().next();
        } else {
            initialSku = "";
        }

        BigDecimal totalQty = BigDecimal.ZERO;
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<Long, BigDecimal> qtyByDepot = new LinkedHashMap<>();
        for (Long d : depots) qtyByDepot.put(d, BigDecimal.ZERO);

        for (String sku : skus) {
            BigDecimal qty = BigDecimal.ZERO;
            BigDecimal amount = BigDecimal.ZERO;
            if (sku.equals(initialSku) && initialQty.signum() != 0) {
                qty = qty.add(initialQty);
                amount = amount.add(initialQty.multiply(openingPrice));
            }
            BigDecimal avg = qty.signum() > 0 && amount.signum() > 0
                    ? amount.divide(qty, 8, RoundingMode.HALF_UP) : openingPrice;

            for (Map<String, Object> move : moves) {
                if (!sku.equals(nvlStr(move.get("sku")))) continue;
                String type = str(move.get("type"));
                String subType = str(move.get("sub_type"));
                Long fromId = toLong(move.get("depot_id"));
                Long toId = toLong(move.get("another_depot_id"));
                BigDecimal rawBasic = toBigDecimal(move.get("basic_number"));
                if (rawBasic == null && toBigDecimal(move.get("oper_number")) != null) {
                    BigDecimal ratio = toBigDecimal(move.get("pack_ratio"));
                    rawBasic = toBigDecimal(move.get("oper_number")).abs()
                            .multiply(ratio == null ? BigDecimal.ONE : ratio.abs());
                }
                if (rawBasic == null || rawBasic.signum() == 0) continue;
                BigDecimal basic = rawBasic.abs();
                BigDecimal lineValue = toBigDecimal(move.get("all_price"));
                if (lineValue != null) {
                    lineValue = lineValue.abs();
                } else {
                    BigDecimal unitPrice = toBigDecimal(move.get("unit_price"));
                    if (unitPrice != null) lineValue = basic.multiply(unitPrice.abs());
                }
                boolean isTransfer = "调拨".equals(subType);
                String materialType = str(move.get("material_type"));

                if ("入库".equals(type)) {
                    BigDecimal inCost = lineValue != null ? lineValue : basic.multiply(avg);
                    qty = qty.add(basic);
                    amount = amount.add(inCost);
                    if (fromId != null && depots.contains(fromId)) {
                        addDepotQty(qtyByDepot, fromId, basic);
                    }
                } else if ("出库".equals(type)) {
                    if (isTransfer) {
                        boolean fromIn = fromId != null && depots.contains(fromId);
                        boolean toIn = toId != null && depots.contains(toId);
                        if (fromIn && toIn) {
                            // intra-store transfer: quantity moves between warehouses, cost unchanged
                        } else if (fromIn) {
                            BigDecimal outCost = lineValue != null ? lineValue : basic.multiply(avg);
                            qty = qty.subtract(basic);
                            amount = amount.subtract(outCost);
                        } else if (toIn) {
                            BigDecimal inCost = lineValue != null ? lineValue : basic.multiply(avg);
                            qty = qty.add(basic);
                            amount = amount.add(inCost);
                        }
                        // only warehouses of THIS cost bucket belong in its stock snapshot;
                        // the counterpart bucket recomputes its own warehouses separately
                        if (fromId != null && depots.contains(fromId)) addDepotQty(qtyByDepot, fromId, basic.negate());
                        if (toId != null && depots.contains(toId)) addDepotQty(qtyByDepot, toId, basic);
                    } else {
                        BigDecimal outCost;
                        if ("采购退货".equals(subType) && lineValue != null) {
                            outCost = lineValue;
                        } else {
                            outCost = basic.multiply(avg);
                        }
                        qty = qty.subtract(basic);
                        amount = amount.subtract(outCost);
                        if (fromId != null && depots.contains(fromId)) addDepotQty(qtyByDepot, fromId, basic.negate());
                    }
                } else if ("其它".equals(type)) {
                    BigDecimal signedBasic = rawBasic;
                    if ("组装单".equals(subType)) {
                        signedBasic = "组合件".equals(materialType) ? basic : basic.negate();
                    } else if ("拆卸单".equals(subType)) {
                        signedBasic = "普通子件".equals(materialType) ? basic : basic.negate();
                    }
                    qty = qty.add(signedBasic);
                    amount = amount.add(signedBasic.multiply(avg));
                    if (fromId != null && depots.contains(fromId)) addDepotQty(qtyByDepot, fromId, signedBasic);
                }
                if (qty.signum() > 0 && amount.signum() > 0) {
                    avg = amount.divide(qty, 8, RoundingMode.HALF_UP);
                } else if (qty.signum() == 0) {
                    amount = BigDecimal.ZERO;
                }
            }
            if (qty.signum() > 0 && amount.signum() > 0) {
                avg = amount.divide(qty, 8, RoundingMode.HALF_UP);
            }
            upsertSkuCost(tenantId, scope, materialId, sku, qty, amount, avg);
            totalQty = totalQty.add(qty);
            totalAmount = totalAmount.add(amount);
        }
        BigDecimal materialAvg = totalQty.signum() > 0 && totalAmount.signum() > 0
                ? totalAmount.divide(totalQty, 8, RoundingMode.HALF_UP) : openingPrice;
        syncCurrentStock(tenantId, materialId, qtyByDepot, materialAvg);
    }

    private void addDepotQty(Map<Long, BigDecimal> qtyByDepot, Long depotId, BigDecimal delta) {
        if (depotId == null) return;
        BigDecimal cur = qtyByDepot.get(depotId);
        if (cur == null) cur = BigDecimal.ZERO;
        qtyByDepot.put(depotId, cur.add(delta));
    }

    private void upsertSkuCost(long tenantId, String scope, long materialId, String sku,
                               BigDecimal qty, BigDecimal amount, BigDecimal unitPrice) {
        String key = nvlStr(sku);
        if (key.length() > 100) key = key.substring(0, 100);
        List<Map<String, Object>> existing = db.queryForList(
                "select id from jsh_store_sku_cost where tenant_id=? and cost_scope=? and material_id=? and sku=?",
                tenantId, scope, materialId, key);
        Timestamp now = new Timestamp(System.currentTimeMillis());
        if (existing.isEmpty()) {
            db.update("insert into jsh_store_sku_cost(tenant_id,cost_scope,material_id,sku,quantity,amount,unit_price,updated_at) " +
                            "values(?,?,?,?,?,?,?,?)",
                    tenantId, scope, materialId, key, qty, amount, unitPrice, now);
        } else {
            db.update("update jsh_store_sku_cost set quantity=?,amount=?,unit_price=?,updated_at=? where id=?",
                    qty, amount, unitPrice, now, toLong(existing.get(0).get("id")));
        }
    }

    private void syncCurrentStock(long tenantId, long materialId, Map<Long, BigDecimal> qtyByDepot,
                                  BigDecimal unitPrice) {
        for (Map.Entry<Long, BigDecimal> entry : qtyByDepot.entrySet()) {
            Long depotId = entry.getKey();
            BigDecimal qty = entry.getValue() == null ? BigDecimal.ZERO : entry.getValue();
            List<Map<String, Object>> existing = db.queryForList(
                    "select id from jsh_material_current_stock where tenant_id=? and material_id=? " +
                            "and depot_id=? and ifnull(delete_flag,'0')!='1' order by id desc limit 1",
                    tenantId, materialId, depotId);
            if (existing.isEmpty()) {
                db.update("insert into jsh_material_current_stock(material_id,depot_id,current_number,current_unit_price,tenant_id,delete_flag) " +
                        "values(?,?,?,?,?,'0')", materialId, depotId, qty, unitPrice, tenantId);
            } else {
                db.update("update jsh_material_current_stock set current_number=?,current_unit_price=? where id=? and tenant_id=?",
                        qty, unitPrice, toLong(existing.get(0).get("id")), tenantId);
            }
        }
    }

    /** Read back the persisted cost of one store/depot scope + SKU (used by reports and tests). */
    public BigDecimal getUnitPrice(long tenantId, String scope, long materialId, String sku) {
        List<Map<String, Object>> rows = db.queryForList(
                "select unit_price from jsh_store_sku_cost where tenant_id=? and cost_scope=? and material_id=? and sku=?",
                tenantId, scope, materialId, nvlStr(sku));
        return rows.isEmpty() ? null : toBigDecimal(rows.get(0).get("unit_price"));
    }

    /** Read back the persisted cost of a store + material + SKU. */
    public BigDecimal getStoreSkuUnitPrice(long tenantId, long storeId, long materialId, String sku) {
        return getUnitPrice(tenantId, SCOPE_STORE_PREFIX + storeId, materialId, sku);
    }

    /** Cost quantity/amount snapshot for one scope + material + SKU. */
    public Map<String, Object> getCost(long tenantId, long storeId, long materialId, String sku) {
        List<Map<String, Object>> rows = db.queryForList(
                "select quantity,amount,unit_price from jsh_store_sku_cost where tenant_id=? and cost_scope=? and material_id=? and sku=?",
                tenantId, SCOPE_STORE_PREFIX + storeId, materialId, nvlStr(sku));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String placeholders(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(',');
            sb.append('?');
        }
        return sb.toString();
    }

    private static String str(Object value) {
        return value == null ? null : value.toString().trim();
    }

    private static String nvlStr(Object value) {
        String s = str(value);
        return s == null ? "" : s;
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        try {
            return new BigDecimal(value.toString().trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static Long toLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(value.toString().trim());
        } catch (Exception e) {
            return null;
        }
    }

}

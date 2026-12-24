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
import java.util.*;

/**
 * REQ-001: store direct purchase receipt.
 * The purchase bill is posted on the locked HQ accounting depot, then an automatic
 * transfer at the original batch cost moves the goods to the authorized receiving depot.
 */
@Service
public class StorePurchaseService {
    private final JdbcTemplate db;
    private final UserService users;
    private final DepotService depots;
    private final SystemConfigService config;

    public StorePurchaseService(JdbcTemplate db, UserService users, DepotService depots,
                                SystemConfigService config) {
        this.db = db;
        this.users = users;
        this.depots = depots;
        this.config = config;
    }

    private User currentUser() {
        try {
            return users.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    private long tenantOf(User user) {
        if (user == null || user.getTenantId() == null) {
            throw new BusinessRunTimeException(403, "请先登录后再办理采购验收");
        }
        return user.getTenantId();
    }

    private boolean headquartersOperator(User user) {
        JobAccess scope = JobAccess.current();
        if (scope != null) return scope.enterprise;
        return user != null && user.getId() != null && user.getId().equals(user.getTenantId());
    }

    /** New flow is active for every tenant that has started store / accounting HQ setup. */
    public boolean isStoreReceiptFlowActive(User user, String type, String subType) {
        if (user == null || user.getTenantId() == null || user.getTenantId() <= 0) return false;
        if (!"入库".equals(type) || !"采购".equals(subType)) return false;
        try {
            long tenant = user.getTenantId();
            Integer count = db.queryForObject(
                    "select (select count(*) from jsh_store where tenant_id=?) + " +
                    "(select count(*) from jsh_store_depot where tenant_id=?) + " +
                    "(select count(*) from jsh_hq_depot where tenant_id=?)",
                    Integer.class, tenant, tenant, tenant);
            return count != null && count > 0;
        } catch (Exception missingMigration) {
            return false;
        }
    }

    public boolean isStoreReceiptHeader(Long headerId) {
        if (headerId == null) return false;
        try {
            List<Map<String, Object>> rows = db.queryForList(
                    "select store_receipt_flag,type,sub_type from jsh_depot_head where id=? and ifnull(delete_flag,'0')!='1'",
                    headerId);
            if (rows.isEmpty()) return false;
            Map<String, Object> h = rows.get(0);
            return "1".equals(str(h.get("store_receipt_flag"))) &&
                    "入库".equals(str(h.get("type"))) && "采购".equals(str(h.get("sub_type")));
        } catch (Exception missingMigration) {
            return false;
        }
    }

    public boolean isAutoTransferHeader(Long headerId) {
        if (headerId == null) return false;
        try {
            List<Map<String, Object>> rows = db.queryForList(
                    "select source_header_id from jsh_depot_head where id=? and ifnull(delete_flag,'0')!='1'",
                    headerId);
            return !rows.isEmpty() && rows.get(0).get("source_header_id") != null;
        } catch (Exception missingMigration) {
            return false;
        }
    }

    public void markStoreReceipt(Long tenant, Long headerId) {
        db.update("update jsh_depot_head set store_receipt_flag='1' where tenant_id=? and id=?",
                tenant, headerId);
    }

    private Map<String, Object> accountingDepot(long tenant, boolean lock) {
        String sql = "select d.id,d.name,d.enabled,d.delete_flag,d.type from jsh_hq_depot h " +
                "join jsh_depot d on d.tenant_id=h.tenant_id and d.id=h.depot_id " +
                "where h.tenant_id=? and h.accounting_slot=1" + (lock ? " for update" : "");
        List<Map<String, Object>> list = db.queryForList(sql, tenant);
        return list.isEmpty() ? null : list.get(0);
    }

    private Set<Long> allowedPhysicalDepots() throws Exception {
        Set<Long> ids = new LinkedHashSet<>();
        JSONArray arr = depots.findDepotByCurrentUser();
        for (int i = 0; i < arr.size(); i++) {
            ids.add(arr.getJSONObject(i).getLong("id"));
        }
        return ids;
    }

    private Map<String, Object> activeDepot(long tenant, Long depotId) {
        List<Map<String, Object>> list = db.queryForList(
                "select id,name,type,enabled,delete_flag,tenant_id from jsh_depot where tenant_id=? and id=?",
                tenant, depotId);
        return list.isEmpty() ? null : list.get(0);
    }

    private Map<String, Object> storeOfDepot(long tenant, Long depotId) {
        List<Map<String, Object>> list = db.queryForList(
                "select b.store_id,s.code as store_code,s.name as store_name,s.enabled as store_enabled,'0' as store_delete " +
                "from jsh_store_depot b join jsh_store s on s.tenant_id=b.tenant_id and s.id=b.store_id " +
                "where b.tenant_id=? and b.depot_id=?", tenant, depotId);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * Transform purchase-in rows for the store receipt flow: keep the operator's
     * selected depot as receive_depot_id, lock depot_id to the accounting HQ.
     */
    public String prepareRows(User user, String rowsJson) throws Exception {
        long tenant = tenantOf(user);
        Map<String, Object> hq = accountingDepot(tenant, false);
        if (hq == null) throw new BusinessRunTimeException(400, "未配置核算总仓，无法录入门店直收采购");
        if (!truthy(hq.get("enabled")) || "1".equals(str(hq.get("delete_flag"))) ||
                toLong(hq.get("type")) == null || toLong(hq.get("type")) != DepotService.ACCOUNTING_TYPE) {
            throw new BusinessRunTimeException(400, "核算总仓已停用或不可用，不能保存采购入库");
        }
        long hqId = toLong(hq.get("id"));
        JSONArray rows = JSONArray.parseArray(rowsJson);
        if (rows == null || rows.isEmpty()) {
            throw new BusinessRunTimeException(400, "采购入库明细不能为空");
        }
        Set<Long> allowed = allowedPhysicalDepots();
        boolean hqOperator = headquartersOperator(user);
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            Long receiveId = toLong(row.get("receiveDepotId"));
            if (receiveId == null) {
                receiveId = toLong(row.get("depotId"));
            }
            if (receiveId == null) {
                throw new BusinessRunTimeException(400, "请选择收货仓");
            }
            if (receiveId == hqId) {
                if (!hqOperator) {
                    throw new BusinessRunTimeException(403, "越权：当前用户不能选择核算总仓作为收货仓");
                }
            } else {
                Map<String, Object> depot = activeDepot(tenant, receiveId);
                if (depot == null) throw new BusinessRunTimeException(400, "收货仓不存在或不属于当前企业");
                if (str(depot.get("type")) != null && toLong(depot.get("type")) != 0) {
                    throw new BusinessRunTimeException(400, "收货仓必须是门店实物仓");
                }
                if (!truthy(depot.get("enabled")) || "1".equals(str(depot.get("delete_flag")))) {
                    throw new BusinessRunTimeException(400, "收货仓已停用或不可用");
                }
                if (!allowed.contains(receiveId)) {
                    throw new BusinessRunTimeException(403, "越权：收货仓不在当前用户授权范围");
                }
                Map<String, Object> store = storeOfDepot(tenant, receiveId);
                if (store == null) throw new BusinessRunTimeException(400, "收货仓未绑定门店");
                if (!truthy(store.get("store_enabled")) || "1".equals(str(store.get("store_delete")))) {
                    throw new BusinessRunTimeException(400, "收货仓所属门店已停用");
                }
            }
            row.put("receiveDepotId", receiveId);
            row.put("depotId", hqId);
        }
        return rows.toJSONString();
    }

    private static class ReceiptRow {
        Map<String, Object> item;
        Long materialId;
        Long receiveDepotId;
        Long storeId;
        BigDecimal basicNumber;
        BigDecimal lineAmount;
    }

    private Map<String, Object> auditResult(long headerId, Map<String, Object> link) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "POSTED");
        result.put("purchaseHeaderId", headerId);
        result.put("transferHeaderId", link.get("transfer_header_id"));
        result.put("totalAmount", link.get("total_amount"));
        result.put("storeId", link.get("store_id"));
        Long transferId = toLong(link.get("transfer_header_id"));
        if (transferId != null) {
            List<String> numbers = db.queryForList("select number from jsh_depot_head where id=? and tenant_id=?",
                    String.class, transferId, link.get("tenant_id"));
            result.put("transferNumber", numbers.isEmpty() ? null : numbers.get(0));
        }
        result.put("internalEntries", db.queryForList(
                "select direction,store_id,source_header_id,source_number,amount from jsh_internal_transaction " +
                "where tenant_id=? and source_header_id=? and event_type='STORE_PURCHASE' order by id",
                link.get("tenant_id"), headerId));
        return result;
    }

    /** Audit and post a saved store receipt purchase bill atomically. Idempotent. */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> auditReceipt(Long headerId) throws Exception {
        List<Map<String, Object>> heads = db.queryForList(
                "select * from jsh_depot_head where id=? and ifnull(delete_flag,'0')!='1' for update", headerId);
        if (heads.isEmpty()) throw new BusinessRunTimeException(400, "采购入库单不存在或已删除");
        Map<String, Object> head = heads.get(0);
        Long tenant = toLong(head.get("tenant_id"));
        User user = currentUser();
        if (user != null && user.getTenantId() != null && !user.getTenantId().equals(tenant)) {
            throw new BusinessRunTimeException(403, "越权：不能操作其他企业的采购入库单");
        }
        if (!"入库".equals(str(head.get("type"))) || !"采购".equals(str(head.get("sub_type"))) ||
                !"1".equals(str(head.get("store_receipt_flag")))) {
            throw new BusinessRunTimeException(400, "该单据不是门店直收采购单");
        }
        List<Map<String, Object>> existing = db.queryForList(
                "select * from jsh_store_purchase_transfer where tenant_id=? and source_header_id=? for update",
                tenant, headerId);
        if (!existing.isEmpty()) {
            return auditResult(headerId, existing.get(0));
        }
        if (!"0".equals(str(head.get("status")))) {
            throw new BusinessRunTimeException(400, "单据已审核但缺少自动调拨记录，请核对数据一致性");
        }

        Map<String, Object> hq = accountingDepot(tenant, true);
        if (hq == null) throw new BusinessRunTimeException(400, "自动调拨失败：未配置核算总仓");
        if (!truthy(hq.get("enabled")) || "1".equals(str(hq.get("delete_flag"))) ||
                toLong(hq.get("type")) == null || toLong(hq.get("type")) != DepotService.ACCOUNTING_TYPE) {
            throw new BusinessRunTimeException(400, "自动调拨失败：核算总仓已停用或不可用");
        }
        long hqId = toLong(hq.get("id"));
        Set<Long> allowed = allowedPhysicalDepots();
        boolean hqOperator = headquartersOperator(user);

        List<Map<String, Object>> items = db.queryForList(
                "select * from jsh_depot_item where header_id=? and ifnull(delete_flag,'0')!='1' order by id",
                headerId);
        if (items.isEmpty()) throw new BusinessRunTimeException(400, "自动调拨失败：采购入库明细为空");

        List<ReceiptRow> rows = new ArrayList<>();
        Map<Long, Long> storeByDepot = new LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            Long depotId = toLong(item.get("depot_id"));
            if (depotId == null || depotId != hqId) {
                throw new BusinessRunTimeException(400, "自动调拨失败：采购入库明细未记在核算总仓");
            }
            Long receiveId = toLong(item.get("receive_depot_id"));
            if (receiveId == null) throw new BusinessRunTimeException(400, "自动调拨失败：明细缺少收货仓");
            ReceiptRow row = new ReceiptRow();
            row.item = item;
            row.materialId = toLong(item.get("material_id"));
            row.receiveDepotId = receiveId;
            row.basicNumber = absolute(toBigDecimal(item.get("basic_number")));
            if (row.basicNumber == null || row.basicNumber.signum() <= 0) {
                BigDecimal oper = toBigDecimal(item.get("oper_number"));
                BigDecimal ratio = toBigDecimal(item.get("pack_ratio"));
                if (oper != null) row.basicNumber = oper.abs().multiply(ratio == null ? BigDecimal.ONE : ratio.abs());
            }
            if (row.basicNumber == null || row.basicNumber.signum() <= 0) {
                throw new BusinessRunTimeException(400, "自动调拨失败：存在数量为零的明细");
            }
            BigDecimal amount = toBigDecimal(item.get("all_price"));
            if (amount == null) {
                BigDecimal unitPrice = toBigDecimal(item.get("unit_price"));
                BigDecimal oper = toBigDecimal(item.get("oper_number"));
                amount = (unitPrice != null && oper != null) ? unitPrice.multiply(oper) : BigDecimal.ZERO;
            }
            row.lineAmount = amount.abs();

            if (receiveId == hqId) {
                if (!hqOperator) {
                    throw new BusinessRunTimeException(403, "越权：当前用户不能将核算总仓作为收货仓");
                }
                row.storeId = null;
            } else {
                Map<String, Object> receive = activeDepot(tenant, receiveId);
                if (receive == null) {
                    throw new BusinessRunTimeException(400, "自动调拨失败：收货仓不存在或不属于当前企业");
                }
                if (toLong(receive.get("type")) == null || toLong(receive.get("type")) != 0) {
                    throw new BusinessRunTimeException(400, "自动调拨失败：收货仓必须是门店实物仓");
                }
                if (!truthy(receive.get("enabled")) || "1".equals(str(receive.get("delete_flag")))) {
                    throw new BusinessRunTimeException(400, "自动调拨失败：收货仓已停用或不可用");
                }
                Map<String, Object> store = storeOfDepot(tenant, receiveId);
                if (store == null) {
                    throw new BusinessRunTimeException(400, "自动调拨失败：收货仓未绑定门店");
                }
                if (!truthy(store.get("store_enabled")) || "1".equals(str(store.get("store_delete")))) {
                    throw new BusinessRunTimeException(400, "自动调拨失败：收货仓所属门店已停用");
                }
                if (user != null && !allowed.contains(receiveId)) {
                    throw new BusinessRunTimeException(403, "越权：当前用户没有收货仓权限，整笔不入账");
                }
                row.storeId = toLong(store.get("store_id"));
                storeByDepot.put(receiveId, row.storeId);
            }
            rows.add(row);
        }

        List<ReceiptRow> transferRows = new ArrayList<>();
        for (ReceiptRow row : rows) {
            if (!row.receiveDepotId.equals(hqId)) transferRows.add(row);
        }
        BigDecimal transferTotal = BigDecimal.ZERO;
        Map<Long, BigDecimal> amountByStore = new LinkedHashMap<>();
        for (ReceiptRow row : transferRows) {
            transferTotal = transferTotal.add(row.lineAmount);
            amountByStore.merge(row.storeId, row.lineAmount, BigDecimal::add);
        }

        Long transferHeaderId = null;
        Long singleStoreId = null;
        Long singleReceiveDepot = null;
        try {
            if (!transferRows.isEmpty()) {
                String transferNumber = uniqueTransferNumber(tenant, headerId);
                long creator = user != null && user.getId() != null ? user.getId() : toLong(head.get("creator"));
                db.update("insert into jsh_depot_head(type,sub_type,default_number,number,create_time,oper_time," +
                                "organ_id,creator,change_amount,total_price,pay_type,remark,discount,discount_money," +
                                "discount_last_money,other_money,deposit,last_deposit,debt,last_debt,status,purchase_status," +
                                "source,tenant_id,delete_flag,store_receipt_flag,source_header_id) " +
                                "values('出库','调拨',?,?,now(),?,null,?,0,?,'现付',?,0,0,?,0,0,0,0,0,'1','0','0',?,'0','0',?)",
                        transferNumber, transferNumber, head.get("oper_time"), creator, transferTotal,
                        "由采购入库单" + str(head.get("number")) + "自动生成，按原成本调拨至收货仓", transferTotal,
                        tenant, headerId);
                List<Long> tids = db.queryForList(
                        "select id from jsh_depot_head where tenant_id=? and number=?", Long.class, tenant, transferNumber);
                if (tids.isEmpty()) throw new IllegalStateException("自动调拨单写入失败");
                transferHeaderId = tids.get(0);
                for (ReceiptRow row : transferRows) {
                    Map<String, Object> it = row.item;
                    db.update("insert into jsh_depot_item(header_id,material_id,material_extend_id,material_unit,sku," +
                                    "oper_number,basic_number,pack_ratio,unit_price,purchase_unit_price,tax_unit_price,all_price," +
                                    "remark,depot_id,another_depot_id,receive_depot_id,tax_rate,tax_money,tax_last_money," +
                                    "material_type,sn_list,batch_number,expiration_date,link_id,tenant_id,delete_flag) " +
                                    "values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,null,?,?,?,?,?,?,?,null,?,'0')",
                            transferHeaderId, it.get("material_id"), it.get("material_extend_id"), it.get("material_unit"),
                            it.get("sku"), it.get("oper_number"), it.get("basic_number"), it.get("pack_ratio"),
                            it.get("unit_price"), it.get("purchase_unit_price"), it.get("tax_unit_price"),
                            row.lineAmount, it.get("remark"), hqId, row.receiveDepotId,
                            it.get("tax_rate"), it.get("tax_money"), it.get("tax_last_money"), it.get("material_type"),
                            it.get("sn_list"), it.get("batch_number"), it.get("expiration_date"), tenant);
                }
                if (storeByDepot.size() == 1) {
                    Map.Entry<Long, Long> entry = storeByDepot.entrySet().iterator().next();
                    singleReceiveDepot = entry.getKey();
                    singleStoreId = entry.getValue();
                }
            }
            db.update("insert into jsh_store_purchase_transfer(tenant_id,source_header_id,source_number," +
                            "transfer_header_id,hq_depot_id,receive_depot_id,store_id,total_amount,status,created_by) " +
                            "values(?,?,?,?,?,?,?,?,?,?)",
                    tenant, headerId, str(head.get("number")), transferHeaderId, hqId, singleReceiveDepot,
                    singleStoreId, rows.stream().map(r -> r.lineAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                    "POSTED", user == null ? null : user.getId());
            for (Map.Entry<Long, BigDecimal> entry : amountByStore.entrySet()) {
                Long storeId = entry.getKey();
                BigDecimal amount = entry.getValue();
                String remark = "采购入库单" + str(head.get("number")) + "自动调拨";
                for (String direction : Arrays.asList("HQ_RECEIVABLE", "STORE_PAYABLE")) {
                    db.update("insert into jsh_internal_transaction(tenant_id,store_id,source_header_id,source_number," +
                                    "transfer_header_id,event_type,direction,amount,biz_time,status,remark,created_by) " +
                                    "values(?,?,?,?,?,?,?,?,?,'1',?,?)",
                            tenant, storeId, headerId, str(head.get("number")), transferHeaderId,
                            "STORE_PURCHASE", direction, amount, head.get("oper_time"), remark,
                            user == null ? null : user.getId());
                }
            }
            db.update("update jsh_depot_head set status='1' where tenant_id=? and id=?", tenant, headerId);
        } catch (BusinessRunTimeException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRunTimeException(400, "自动调拨失败：" + (e.getMessage() == null ? "调拨单写入异常" : e.getMessage()));
        }

        // Refresh per-depot stock and cost after all posting rows are visible in the transaction.
        boolean forceApproval = false;
        try {
            forceApproval = config.getForceApprovalFlag();
        } catch (Exception ignored) {
        }
        Set<String> affected = new LinkedHashSet<>();
        for (ReceiptRow row : rows) {
            affected.add(row.materialId + ":" + hqId);
            if (!row.receiveDepotId.equals(hqId)) {
                affected.add(row.materialId + ":" + row.receiveDepotId);
            }
        }
        for (String pair : affected) {
            String[] parts = pair.split(":");
            recomputeStockAndCost(tenant, Long.valueOf(parts[0]), Long.valueOf(parts[1]), forceApproval);
        }

        List<Map<String, Object>> link = db.queryForList(
                "select * from jsh_store_purchase_transfer where tenant_id=? and source_header_id=?",
                tenant, headerId);
        return auditResult(headerId, link.get(0));
    }

    private String uniqueTransferNumber(long tenant, long headerId) {
        String base = "AUTOZZ" + headerId;
        String number = base;
        int suffix = 0;
        while (!db.queryForList("select id from jsh_depot_head where tenant_id=? and number=?",
                Long.class, tenant, number).isEmpty()) {
            suffix++;
            String tail = "-" + suffix;
            number = base.substring(0, Math.min(base.length(), 50 - tail.length())) + tail;
        }
        return number;
    }

    private void recomputeStockAndCost(long tenant, long materialId, long depotId, boolean forceApproval) {
        BigDecimal initialQty = BigDecimal.ZERO;
        List<BigDecimal> initial = db.queryForList(
                "select ifnull(number,0) from jsh_material_initial_stock where material_id=? and depot_id=? " +
                "and ifnull(delete_flag,'0')!='1' and (tenant_id=? or tenant_id is null)",
                BigDecimal.class, materialId, depotId, tenant);
        for (BigDecimal n : initial) if (n != null) initialQty = initialQty.add(n);

        List<Map<String, Object>> current = db.queryForList(
                "select id,current_unit_price from jsh_material_current_stock where tenant_id=? and material_id=? " +
                "and depot_id=? and ifnull(delete_flag,'0')!='1' order by id desc limit 1",
                tenant, materialId, depotId);
        BigDecimal avg = current.isEmpty() ? BigDecimal.ZERO : nvl(toBigDecimal(current.get(0).get("current_unit_price")));
        BigDecimal qty = initialQty;
        BigDecimal amount = qty.multiply(avg);

        String sql = "select dh.id, dh.type, dh.sub_type, di.basic_number, di.oper_number, di.pack_ratio, " +
                "di.unit_price, di.all_price, di.depot_id, di.another_depot_id " +
                "from jsh_depot_head dh join jsh_depot_item di on di.header_id=dh.id " +
                "where dh.tenant_id=? and ifnull(dh.delete_flag,'0')!='1' and ifnull(di.delete_flag,'0')!='1' " +
                "and di.material_id=? " +
                "and (ifnull(dh.store_receipt_flag,'0')!='1' or dh.status in ('1','2','3')) " +
                (forceApproval ? "and dh.status in ('1','2','3') " : "") +
                "and ((dh.type='入库' and di.depot_id=?) or (dh.type='出库' and di.depot_id=?) " +
                "or (dh.sub_type='调拨' and di.depot_id=?) or (dh.sub_type='调拨' and di.another_depot_id=?)) " +
                "order by dh.oper_time asc, dh.id asc, di.id asc";
        List<Map<String, Object>> moves = db.queryForList(sql, tenant, materialId, depotId, depotId, depotId, depotId);
        for (Map<String, Object> move : moves) {
            String type = str(move.get("type"));
            String subType = str(move.get("sub_type"));
            BigDecimal basic = toBigDecimal(move.get("basic_number"));
            if (basic == null && toBigDecimal(move.get("oper_number")) != null) {
                BigDecimal ratio = toBigDecimal(move.get("pack_ratio"));
                basic = toBigDecimal(move.get("oper_number")).abs().multiply(ratio == null ? BigDecimal.ONE : ratio.abs());
            }
            basic = absolute(basic);
            if (basic == null || basic.signum() == 0) continue;
            BigDecimal lineValue = toBigDecimal(move.get("all_price"));
            if (lineValue != null) lineValue = lineValue.abs();
            Long fromId = toLong(move.get("depot_id"));
            Long toId = toLong(move.get("another_depot_id"));
            boolean transfer = "调拨".equals(subType);
            if (transfer) {
                if (fromId != null && fromId == depotId) {
                    BigDecimal outCost = lineValue != null && lineValue.signum() != 0 ? lineValue : basic.multiply(avg);
                    qty = qty.subtract(basic);
                    amount = amount.subtract(outCost);
                }
                if (toId != null && toId == depotId) {
                    BigDecimal inCost = lineValue != null && lineValue.signum() != 0 ? lineValue : basic.multiply(avg);
                    qty = qty.add(basic);
                    amount = amount.add(inCost);
                }
            } else if ("入库".equals(type)) {
                BigDecimal inCost = lineValue != null ? lineValue : basic.multiply(avg);
                qty = qty.add(basic);
                amount = amount.add(inCost);
            } else if ("出库".equals(type)) {
                BigDecimal outCost = basic.multiply(avg);
                qty = qty.subtract(basic);
                amount = amount.subtract(outCost);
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
        if (current.isEmpty()) {
            db.update("insert into jsh_material_current_stock(material_id,depot_id,current_number,current_unit_price,tenant_id,delete_flag) " +
                    "values(?,?,?,?,?,'0')", materialId, depotId, qty, avg, tenant);
        } else {
            db.update("update jsh_material_current_stock set current_number=?,current_unit_price=? where id=? and tenant_id=?",
                    qty, avg, toLong(current.get(0).get("id")), tenant);
        }
    }

    public Map<String, Object> options() throws Exception {
        User user = currentUser();
        long tenant = tenantOf(user);
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> hq = accountingDepot(tenant, false);
        result.put("active", isStorePurchaseConfigured(tenant));
        if (hq == null) {
            result.put("accountingDepot", null);
            result.put("receivingDepots", Collections.emptyList());
            result.put("stores", Collections.emptyList());
            result.put("defaultReceiveDepotId", null);
            return result;
        }
        Map<String, Object> acct = new LinkedHashMap<>();
        acct.put("id", toLong(hq.get("id")));
        acct.put("name", str(hq.get("name")));
        acct.put("enabled", truthy(hq.get("enabled")) && !"1".equals(str(hq.get("delete_flag"))));
        result.put("accountingDepot", acct);

        Set<Long> allowed = allowedPhysicalDepots();
        List<Map<String, Object>> bound = db.queryForList(
                "select d.id,d.name as depotName,b.store_id as storeId,s.code as storeCode,s.name as storeName," +
                "d.is_default as isDefault from jsh_store_depot b " +
                "join jsh_depot d on d.tenant_id=b.tenant_id and d.id=b.depot_id " +
                "join jsh_store s on s.tenant_id=b.tenant_id and s.id=b.store_id " +
                "where b.tenant_id=? and d.type=0 and d.enabled=true and ifnull(d.delete_flag,'0')!='1' " +
                "and s.enabled=true order by s.code, d.is_default desc, d.id",
                tenant);
        List<Map<String, Object>> receiving = new ArrayList<>();
        Map<Long, Map<String, Object>> stores = new LinkedHashMap<>();
        for (Map<String, Object> row : bound) {
            Long id = toLong(row.get("id"));
            if (!allowed.contains(id)) continue;
            Map<String, Object> depot = new LinkedHashMap<>();
            depot.put("id", id);
            depot.put("depotName", row.get("depotName"));
            depot.put("storeId", row.get("storeId"));
            depot.put("storeCode", row.get("storeCode"));
            depot.put("storeName", row.get("storeName"));
            depot.put("isDefault", truthy(row.get("isDefault")));
            receiving.add(depot);
            Long storeId = toLong(row.get("storeId"));
            Map<String, Object> store = stores.get(storeId);
            if (store == null) {
                store = new LinkedHashMap<>();
                store.put("id", storeId);
                store.put("code", row.get("storeCode"));
                store.put("name", row.get("storeName"));
                store.put("depots", new ArrayList<Map<String, Object>>());
                stores.put(storeId, store);
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> ds = (List<Map<String, Object>>) store.get("depots");
            ds.add(depot);
        }
        if (headquartersOperator(user)) {
            Map<String, Object> depot = new LinkedHashMap<>();
            depot.put("id", toLong(hq.get("id")));
            depot.put("depotName", str(hq.get("name")) + "（核算总仓）");
            depot.put("storeId", null);
            depot.put("storeCode", "HQ");
            depot.put("storeName", "总部");
            depot.put("isDefault", true);
            depot.put("isHeadquarters", true);
            receiving.add(0, depot);
        }
        result.put("receivingDepots", receiving);
        result.put("stores", new ArrayList<>(stores.values()));
        Object defaultId = null;
        for (Map<String, Object> depot : receiving) {
            if (truthy(depot.get("isDefault")) && !truthy(depot.get("isHeadquarters"))) {
                defaultId = depot.get("id");
                break;
            }
        }
        if (defaultId == null && !receiving.isEmpty()) defaultId = receiving.get(0).get("id");
        result.put("defaultReceiveDepotId", defaultId);
        return result;
    }

    private boolean isStorePurchaseConfigured(long tenant) {
        try {
            Integer count = db.queryForObject(
                    "select (select count(*) from jsh_store where tenant_id=?) + (select count(*) from jsh_hq_depot where tenant_id=?)",
                    Integer.class, tenant, tenant);
            return count != null && count > 0;
        } catch (Exception e) {
            return false;
        }
    }

    public Map<String, Object> receiptDetail(Long id, String number) throws Exception {
        User user = currentUser();
        long tenant = tenantOf(user);
        List<Map<String, Object>> heads;
        if (id != null) {
            heads = db.queryForList("select * from jsh_depot_head where tenant_id=? and id=? and ifnull(delete_flag,'0')!='1'", tenant, id);
        } else if (number != null && !number.trim().isEmpty()) {
            heads = db.queryForList("select * from jsh_depot_head where tenant_id=? and number=? and ifnull(delete_flag,'0')!='1'", tenant, number.trim());
        } else {
            throw new BusinessRunTimeException(400, "请提供单据编号或ID");
        }
        if (heads.isEmpty()) throw new BusinessRunTimeException(404, "单据不存在");
        Map<String, Object> queriedHead = heads.get(0);
        Long queriedId = toLong(queriedHead.get("id"));
        Long sourceHeaderId = toLong(queriedHead.get("source_header_id"));
        Map<String, Object> head = queriedHead;
        if (sourceHeaderId != null && "调拨".equals(str(queriedHead.get("sub_type")))) {
            List<Map<String, Object>> source = db.queryForList(
                    "select * from jsh_depot_head where tenant_id=? and id=? and ifnull(delete_flag,'0')!='1'",
                    tenant, sourceHeaderId);
            if (!source.isEmpty()) head = source.get(0);
        }
        Long headerId = toLong(head.get("id"));
        List<Map<String, Object>> items = db.queryForList(
                "select i.id,i.material_id,i.material_unit,i.oper_number,i.basic_number,i.pack_ratio,i.unit_price,i.all_price," +
                "i.depot_id,i.receive_depot_id,i.another_depot_id,i.batch_number,d.name as receive_depot_name," +
                "src.name as accounting_depot_name,m.name as material_name from jsh_depot_item i " +
                "left join jsh_depot d on d.tenant_id=i.tenant_id and d.id=i.receive_depot_id " +
                "left join jsh_depot src on src.tenant_id=i.tenant_id and src.id=i.depot_id " +
                "left join jsh_material m on m.tenant_id=i.tenant_id and m.id=i.material_id " +
                "where i.tenant_id=? and i.header_id=? and ifnull(i.delete_flag,'0')!='1' order by i.id", tenant, headerId);
        if (!headquartersOperator(user)) {
            Set<Long> allowed = allowedPhysicalDepots();
            for (Map<String, Object> item : items) {
                Long receiveId = toLong(item.get("receive_depot_id"));
                if (receiveId != null && !allowed.contains(receiveId)) {
                    throw new BusinessRunTimeException(403, "当前岗位无权查看该门店的采购入库明细");
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("purchase", head);
        result.put("items", items);
        Map<String, Object> acct = accountingDepot(tenant, false);
        if (acct != null) {
            Map<String, Object> acctInfo = new LinkedHashMap<>();
            acctInfo.put("id", toLong(acct.get("id")));
            acctInfo.put("name", str(acct.get("name")));
            acctInfo.put("enabled", truthy(acct.get("enabled")) && !"1".equals(str(acct.get("delete_flag"))));
            result.put("accountingDepot", acctInfo);
        }
        List<Map<String, Object>> links = db.queryForList(
                "select * from jsh_store_purchase_transfer where tenant_id=? and source_header_id=?", tenant, headerId);
        if (!links.isEmpty()) {
            Map<String, Object> link = links.get(0);
            result.put("link", link);
            Long transferId = toLong(link.get("transfer_header_id"));
            if (transferId != null) {
                List<Map<String, Object>> transfers = db.queryForList(
                        "select * from jsh_depot_head where tenant_id=? and id=? and ifnull(delete_flag,'0')!='1'", tenant, transferId);
                if (!transfers.isEmpty()) {
                    result.put("transfer", transfers.get(0));
                    result.put("transferItems", db.queryForList(
                            "select i.*,d.name as target_depot_name from jsh_depot_item i " +
                            "left join jsh_depot d on d.tenant_id=i.tenant_id and d.id=i.another_depot_id " +
                            "where i.header_id=? and ifnull(i.delete_flag,'0')!='1' order by i.id", transferId));
                }
            }
        }
        if (sourceHeaderId != null && "调拨".equals(str(queriedHead.get("sub_type")))) {
            result.put("queriedTransfer", queriedHead);
            result.put("sourcePurchaseNumber", str(head.get("number")));
        }
        result.put("internalEntries", db.queryForList(
                "select * from jsh_internal_transaction where tenant_id=? and source_header_id=? order by id", tenant, headerId));
        Map<String, Object> checks = new LinkedHashMap<>();
        checks.put("purchasePosted", "1".equals(str(head.get("status"))));
        checks.put("purchaseCount", 1);
        checks.put("transferCount", links.isEmpty() || links.get(0).get("transfer_header_id") == null ? 0 : 1);
        result.put("checks", checks);
        return result;
    }

    /** Enrich list rows with HQ/receiving depot names and linked auto-transfer bill numbers for display. */
    public void enrichBillList(List<com.jsh.erp.datasource.vo.DepotHeadVo4List> list) {
        if (list == null || list.isEmpty()) return;
        for (com.jsh.erp.datasource.vo.DepotHeadVo4List dh : list) {
            if (dh == null || dh.getId() == null) continue;
            Long tenant = dh.getTenantId();
            if (tenant == null) continue;
            try {
                if ("入库".equals(dh.getType()) && "采购".equals(dh.getSubType())) {
                    List<Map<String, Object>> names = db.queryForList(
                            "select group_concat(distinct src.name order by src.name separator '、') as acct_name," +
                            "group_concat(distinct dst.name order by dst.name separator '、') as receive_name " +
                            "from jsh_depot_item i " +
                            "left join jsh_depot src on src.tenant_id=i.tenant_id and src.id=i.depot_id " +
                            "left join jsh_depot dst on dst.tenant_id=i.tenant_id and dst.id=i.receive_depot_id " +
                            "where i.tenant_id=? and i.header_id=? and ifnull(i.delete_flag,'0')!='1'",
                            tenant, dh.getId());
                    if (!names.isEmpty()) {
                        dh.setAccountingDepotName(str(names.get(0).get("acct_name")));
                        dh.setReceiveDepotName(str(names.get(0).get("receive_name")));
                    }
                    List<String> transfers = db.queryForList(
                            "select d.number from jsh_store_purchase_transfer t " +
                            "join jsh_depot_head d on d.tenant_id=t.tenant_id and d.id=t.transfer_header_id " +
                            "where t.tenant_id=? and t.source_header_id=? and ifnull(d.delete_flag,'0')!='1' limit 1",
                            String.class, tenant, dh.getId());
                    if (!transfers.isEmpty()) dh.setAutoTransferNumber(transfers.get(0));
                } else if ("出库".equals(dh.getType()) && "调拨".equals(dh.getSubType())) {
                    List<Map<String, Object>> names = db.queryForList(
                            "select group_concat(distinct src.name order by src.name separator '、') as acct_name," +
                            "group_concat(distinct dst.name order by dst.name separator '、') as receive_name " +
                            "from jsh_depot_item i " +
                            "left join jsh_depot src on src.tenant_id=i.tenant_id and src.id=i.depot_id " +
                            "left join jsh_depot dst on dst.tenant_id=i.tenant_id and dst.id=i.another_depot_id " +
                            "where i.tenant_id=? and i.header_id=? and ifnull(i.delete_flag,'0')!='1'",
                            tenant, dh.getId());
                    if (!names.isEmpty()) {
                        dh.setAccountingDepotName(str(names.get(0).get("acct_name")));
                        dh.setReceiveDepotName(str(names.get(0).get("receive_name")));
                    }
                    List<Long> sourceIds = db.queryForList(
                            "select source_header_id from jsh_depot_head where tenant_id=? and id=? and ifnull(delete_flag,'0')!='1'",
                            Long.class, tenant, dh.getId());
                    if (!sourceIds.isEmpty() && sourceIds.get(0) != null) {
                        List<String> source = db.queryForList(
                                "select number from jsh_depot_head where tenant_id=? and id=? and ifnull(delete_flag,'0')!='1'",
                                String.class, tenant, sourceIds.get(0));
                        if (!source.isEmpty()) dh.setSourceBillNumber(source.get(0));
                    }
                }
            } catch (Exception ignored) {
                // Display enrichment must never block the list page.
            }
        }
    }

    public Map<String, Object> internalLedger(Long storeId, String beginTime, String endTime) throws Exception {
        User user = currentUser();
        long tenant = tenantOf(user);
        Set<Long> visibleStores = new LinkedHashSet<>();
        JSONArray depotsArr = depots.findDepotByCurrentUser();
        Set<Long> allowedDepots = new HashSet<>();
        for (int i = 0; i < depotsArr.size(); i++) allowedDepots.add(depotsArr.getJSONObject(i).getLong("id"));
        List<Map<String, Object>> links = db.queryForList(
                "select store_id,depot_id from jsh_store_depot where tenant_id=?", tenant);
        for (Map<String, Object> row : links) {
            if (allowedDepots.contains(toLong(row.get("depot_id")))) visibleStores.add(toLong(row.get("store_id")));
        }
        boolean unrestricted = user != null && user.getId() != null && user.getId().equals(user.getTenantId());
        JobAccess scope = JobAccess.current();
        if (scope != null && scope.enterprise) unrestricted = true;
        if (storeId != null && !unrestricted && !visibleStores.contains(storeId)) {
            throw new BusinessRunTimeException(403, "当前岗位无权查看该门店内部往来");
        }
        StringBuilder sql = new StringBuilder(
                "select t.id,t.store_id,s.name as store_name,t.source_header_id,t.source_number,t.transfer_header_id," +
                "t.event_type,t.direction,t.amount,t.biz_time,t.status,t.remark,t.created_at " +
                "from jsh_internal_transaction t left join jsh_store s on s.tenant_id=t.tenant_id and s.id=t.store_id " +
                "where t.tenant_id=? and t.status='1' ");
        List<Object> args = new ArrayList<>();
        args.add(tenant);
        if (storeId != null) {
            sql.append("and t.store_id=? ");
            args.add(storeId);
        } else if (!unrestricted) {
            if (visibleStores.isEmpty()) {
                sql.append("and 1=0 ");
            } else {
                sql.append("and t.store_id in (");
                int i = 0;
                for (Long sid : visibleStores) {
                    sql.append(i++ == 0 ? "?" : ",?");
                    args.add(sid);
                }
                sql.append(") ");
            }
        }
        if (beginTime != null && !beginTime.trim().isEmpty()) {
            sql.append("and t.biz_time >= ? ");
            args.add(beginTime.trim());
        }
        if (endTime != null && !endTime.trim().isEmpty()) {
            sql.append("and t.biz_time <= ? ");
            args.add(endTime.trim());
        }
        sql.append("order by t.store_id,t.id");
        List<Map<String, Object>> rows = db.queryForList(sql.toString(), args.toArray());
        BigDecimal hqReceivable = BigDecimal.ZERO, storePayable = BigDecimal.ZERO;
        BigDecimal hqPayable = BigDecimal.ZERO, storeReceivable = BigDecimal.ZERO;
        Map<Long, Map<String, Object>> byStore = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            BigDecimal amount = nvl(toBigDecimal(row.get("amount")));
            String direction = str(row.get("direction"));
            if ("HQ_RECEIVABLE".equals(direction)) hqReceivable = hqReceivable.add(amount);
            if ("STORE_PAYABLE".equals(direction)) storePayable = storePayable.add(amount);
            if ("HQ_PAYABLE".equals(direction)) hqPayable = hqPayable.add(amount);
            if ("STORE_RECEIVABLE".equals(direction)) storeReceivable = storeReceivable.add(amount);
            Long sid = toLong(row.get("store_id"));
            Map<String, Object> group = byStore.get(sid);
            if (group == null) {
                group = new LinkedHashMap<>();
                group.put("storeId", sid);
                group.put("storeName", row.get("store_name"));
                group.put("hqReceivable", BigDecimal.ZERO);
                group.put("storePayable", BigDecimal.ZERO);
                group.put("hqPayable", BigDecimal.ZERO);
                group.put("storeReceivable", BigDecimal.ZERO);
                byStore.put(sid, group);
            }
            if ("HQ_RECEIVABLE".equals(direction)) group.put("hqReceivable", nvl((BigDecimal) group.get("hqReceivable")).add(amount));
            if ("STORE_PAYABLE".equals(direction)) group.put("storePayable", nvl((BigDecimal) group.get("storePayable")).add(amount));
            if ("HQ_PAYABLE".equals(direction)) group.put("hqPayable", nvl((BigDecimal) group.get("hqPayable")).add(amount));
            if ("STORE_RECEIVABLE".equals(direction)) group.put("storeReceivable", nvl((BigDecimal) group.get("storeReceivable")).add(amount));
        }
        for (Map<String, Object> group : byStore.values()) {
            BigDecimal brandReceivable = nvl((BigDecimal) group.get("hqReceivable")).subtract(nvl((BigDecimal) group.get("storePayable")));
            BigDecimal brandPayable = nvl((BigDecimal) group.get("hqPayable")).subtract(nvl((BigDecimal) group.get("storeReceivable")));
            group.put("receivableBalanced", brandReceivable.signum() == 0);
            group.put("payableBalanced", brandPayable.signum() == 0);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("hqReceivable", hqReceivable);
        summary.put("storePayable", storePayable);
        summary.put("hqPayable", hqPayable);
        summary.put("storeReceivable", storeReceivable);
        summary.put("receivableBalanced", hqReceivable.subtract(storePayable).signum() == 0);
        summary.put("payableBalanced", hqPayable.subtract(storeReceivable).signum() == 0);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary);
        result.put("byStore", new ArrayList<>(byStore.values()));
        result.put("rows", rows);
        return result;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal absolute(BigDecimal value) {
        return value == null ? null : value.abs();
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static Long toLong(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean truthy(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        String s = String.valueOf(value).trim();
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "Y".equalsIgnoreCase(s);
    }
}

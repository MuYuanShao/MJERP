# 门店直收采购、总仓自动过账与调拨 · REQ-001

本批实现门店直收采购的统一入账：门店只录入一次实收，系统锁定总部配置的核算总仓，验收生效时先记总仓采购入库，再按本批原成本自动生成总仓到收货仓的调拨单，并按入库成本登记总部内部应收与门店内部应付。采购入库、供应商应付各只计一次。

## 升级与启用

1. 确认已依次应用 001–006。007 只新增字段、索引和台账表，不改写历史单据，也不自动把旧仓改为核算总仓。
2. 执行 [007_store_purchase_transfer.sql](007_store_purchase_transfer.sql)。应用启动不会自动建表。
3. 重新构建并同时发布后端与前端。确认租户已在“仓库管理 → 组织与仓库 → 核算总仓”配置唯一核算总仓，并在门店绑定了收货实物仓。
4. 尚未建立门店/核算总仓的旧租户继续沿用原采购入库逻辑。只要租户已有门店或核算总仓配置，所有采购入库都必须经核算总仓过账。

## 业务规则

- 采购入库明细保存的库存仓库始终是核算总仓（`depot_id`），原选择的收货仓保存在 `receive_depot_id`。采购单主表 `store_receipt_flag='1'` 标记新流程。
- 草稿不增加库存、不生成应付、不生成调拨单或内部往来。草稿保存不更新当前库存与成本。
- 审核（含“保存并审核”）在同一事务内完成：校验核算总仓启用且归属正确、收货仓启用且属于可用门店、当前人员对收货仓有权限；通过后生成一张 `出库/调拨` 自动单（`source_header_id` 指向采购单，明细 `depot_id=核算总仓`、`another_depot_id=收货仓`，数量、单位、批次、单价及金额沿用原采购明细），并更新总仓与门店库存、门店移动平均成本和内部往来。任一校验或写入失败，整笔回滚，采购单保持未审核。
- 收货仓就是核算总仓时跳过调拨，直接增加总仓库存，不产生内部往来。
- 自动调拨单受 `jsh_store_purchase_transfer` 唯一键保护，重复审核返回原结果、不重复生成；自动调拨单禁止修改、删除和直接反审核。已生效的门店直收采购单不能直接反审核或删除。
- 内部往来按业务单保存两笔镜像分录：`HQ_RECEIVABLE`（总部对门店内部应收）和 `STORE_PAYABLE`（门店对总部内部应付），金额为不含税/含税后的本批采购入库成本（沿用采购明细金额）。后续退货、冲销按原业务单追加反向分录，不新增供应商应付。

## 接口

均使用原登录会话，按当前岗位与仓库范围返回数据。

| 接口 | 用途 |
| --- | --- |
| GET `/storePurchase/options` | 返回锁定核算总仓、当前用户可选收货仓（含所属门店与默认仓），采购验收界面用 |
| GET `/storePurchase/receipt?id=` 或 `?number=` | 采购单、自动调拨单与内部往来分录的关联明细 |
| GET `/storePurchase/internal?storeId=&beginTime=&endTime=` | 内部往来明细、分门店汇总、总部与门店镜像合计 |

## 数据核对

```sql
-- 采购单、收货仓与自动调拨关联
SELECT h.number, h.sub_type, h.status, h.store_receipt_flag, h.source_header_id,
       i.depot_id, i.receive_depot_id, i.another_depot_id, i.material_id,
       i.basic_number, i.all_price
FROM jsh_depot_head h JOIN jsh_depot_item i ON i.header_id=h.id
WHERE h.tenant_id=@tenant_id AND h.number LIKE 'CGRKTEST00%'
ORDER BY h.id, i.id;

SELECT t.source_number, t.transfer_header_id, d.number AS transfer_number,
       t.hq_depot_id, t.receive_depot_id, t.store_id, t.total_amount, t.status
FROM jsh_store_purchase_transfer t
JOIN jsh_depot_head d ON d.id=t.transfer_header_id
WHERE t.tenant_id=@tenant_id ORDER BY t.id;

-- 内部往来（总部应收与门店应付镜像）
SELECT store_id, direction, SUM(amount) amount, COUNT(*) entries
FROM jsh_internal_transaction
WHERE tenant_id=@tenant_id AND status='1'
GROUP BY store_id, direction ORDER BY store_id, direction;
```

在 `MJERP-boot` 执行 `mvn.cmd -Dtest=StorePurchaseServiceTest,JobAccessTest test` 运行隔离回归；真实环境还需用门店账号核对采购验收界面、总仓停用/越权/调拨失败回滚和重复提交。

# 第一批改造 · 门店与仓库归属

部署含岗位授权的版本时，在 002 后继续执行 [003 岗位与门店数据权限升级](003_job_access.md)。区域归属变更会同步影响使用区域岗位的人员。

覆盖 REQ-006 及 REQ-038 中的总部、区域、门店层级和仓库用途。每个企业租户是一个总部，原部门树保持独立。门店没有区域时由总部直属。采购自动过账、内部往来、成本迁移及区域报表另行交付。

## 部署顺序

1. 核对目标数据库和备份，确认现有 jsh_depot 是 InnoDB，id 为有符号 BIGINT。若已有同名门店表，先比较结构，IF NOT EXISTS 不会修复不同结构。
2. 在目标库检查现有 jsh_depot.type 的取值。0 表示实物仓，90 保留给核算总仓。如已有其他类型或已有 90 的历史记录，先核对旧库映射再升级。在基础表创建后按顺序运行 [001_store_depot.sql](001_store_depot.sql) 和 [002_store_hierarchy.sql](002_store_hierarchy.sql)。已完成 001 的库只需运行 002。不要在存量数据库重新运行首次安装脚本。应用启动不自动执行迁移。
3. 先部署后端再部署前端。租户管理员进入仓库管理 → 组织与仓库。可先新增区域，再新建门店或调整现有门店的上级组织。将上级设为“总部直属”即可移出区域，仓库绑定不变。新建门店仍须选择至少一个授权实物仓。
4. 总部实物仓从未归属、已启用且可操作的仓库中指定，允许多个。总部与门店不可抢占对方已绑定仓库。仓库停用或用户权限收回后，选项中不再显示该仓库，历史绑定不释放。
5. 每租户可用独立名称新建一个核算总仓，不自动转换旧仓。该专用仓不作为默认仓，不进入实物仓选项，禁止普通修改、删除、停用、期初赋值和手工单据使用。配置完成后不要直接回退到不识别 type=90 的旧应用版本，需先在隔离副本核对兼容性。

## 接口与验收

- GET /MJERP-boot/storeDepot/options 返回 regions、stores、depots。门店 regionId 为空表示直属。实物仓 purpose 分为 UNASSIGNED、HQ_PHYSICAL、STORE_PHYSICAL。普通用户只能看到已授权的总部实物仓、门店实物仓及对应的门店和区域。管理员另见未归属仓库和 accounting 核算总仓。仓库授权范围沿用原系统仓库权限开关。
- POST /MJERP-boot/storeDepot/region 传 code、name 新增区域。POST /MJERP-boot/storeDepot/move 传 storeId、regionId 调整上级，regionId 为 null 时转回直属。创建门店时也可同时传 regionId。
- POST /MJERP-boot/storeDepot/physical 传 depotIds 指定总部实物仓。POST /MJERP-boot/storeDepot/accounting 传 name 新建核算总仓。上述写入仅限当前租户管理员。
- POST /MJERP-boot/storeDepot/bind 仅租户管理员可写。创建时传 code、name、depotIds 数组，追加时传 storeId 和 depotIds。租户和操作人取自登录会话。业务响应 code 为 200 时 data 是门店ID，400 表示输入无效，403 表示未授权，409 表示编码或归属冲突。冲突后刷新核实，不自动覆盖。
- 在 MJERP-boot 下执行 `mvn.cmd -Dtest=StoreDepotServiceTest test`。用隔离内存数据库检查迁移重放、授权、并发竞争、重复绑定及整笔回滚。真实登录验收还需核对管理员建店、普通人员选项过滤、停用仓库隐藏和两个浏览器同时提交。
- 核对历史仓库总数、库存与金额在首次绑定前后不变。按下列只读查询检查已绑定记录，结果中没有门店编码的旧仓库需要业务人员核实归属。

```sql
SELECT d.tenant_id, d.id AS depot_id, d.name AS depot_name, s.code AS store_code,
       s.name AS store_name, b.bound_at
FROM jsh_depot d
LEFT JOIN jsh_store_depot b ON b.tenant_id = d.tenant_id AND b.depot_id = d.id
LEFT JOIN jsh_store s ON s.tenant_id = b.tenant_id AND s.id = b.store_id
WHERE d.delete_flag = '0' AND d.tenant_id = @tenant_id
ORDER BY d.id;
```

执行查询前在当前会话中把 @tenant_id 设置为获授权的目标租户编号。

## SKU、多包装与统一编码

完成 003 后继续按 [004 至 006 升级及预检说明](004_sku_codes.md) 操作。

## 门店直收采购与总仓自动调拨

完成 004 至 006 后按 [007 门店直收采购、总仓自动过账与调拨](007_store_purchase_transfer.md) 执行 007 SQL 并发布前后端，用于 REQ-001。

## 门店直收采购开关与门店 + SKU 成本

完成 007 后继续执行 [008 门店直收采购开关与门店 + SKU 成本](008_store_purchase_switch_and_sku_cost.sql)。

- 008 新增租户级开关 `jsh_system_config.store_purchase_flag`（默认 `'0'` 关闭）及成本表 `jsh_store_sku_cost`（按租户、成本桶、商品、SKU 唯一，成本桶 `S:<store_id>` 表示门店下所有绑定仓库共享成本，`D:<depot_id>` 表示未绑定门店的独立仓库）。
- 开关在 系统管理 → 系统配置 → 门店直收采购 中设置。关闭时保持原有采购入库流程与全局成本逻辑；开启后只有同时完成门店/总仓配置的租户才启用“总仓统一采购、门店直收、自动调拨”流程，采购入库审核与常规库存单据成本更新改为按门店（或独立仓库）+ SKU 重算移动加权平均成本。
- 008 只建表不迁移历史成本。开关开启后，首次发生某商品库存变动的成本桶会按现有单据与期初库存重建该桶的成本；升级前有历史库存且不再发生变动的商品，可在开关开启后通过一次库存调整/修正触发重算。

## 门店价格与商品标签（REQ-002/003/004 基础能力）

完成 008 后执行 [009 门店价格与商品标签](009_store_price_label.sql)。

- 009 新增 `jsh_store_price`（门店 + 商品 + SKU + 零售单位，按 `effective_time` 取最新有效价，无门店价回退 `jsh_material_extend.commodity_decimal` 总部价，门店价可删除恢复总部价）、`jsh_label_template`（标签模板及版本）、`jsh_label_print`（打印/补打历史）。
- 009 新增 `商品管理 → 门店价格与标签` 菜单（URL `/material/store_price`，组件 `/material/StorePriceList`），并自动授权给角色 4（管理员）与角色 10（租户）。若租户使用自定义角色，请按需在角色功能中勾选该菜单。
- 该迁移不改变存量单据、库存与价格数据。

# 第一批改造 · 门店与仓库归属

本次交付 REQ-006 的建档和首次绑定功能。总部在仓库管理中维护归属。采购、调拨、库存计价和报表仍走原有逻辑，暂未使用这份归属表。区域、核算总仓识别、门店岗位授权、归属变更及历史成本迁移留待后续。

## 部署顺序

1. 核对目标数据库和备份，确认现有 jsh_depot 是 InnoDB，id 为有符号 BIGINT。若已有同名门店表，先比较结构，IF NOT EXISTS 不会修复不同结构。
2. 在已选定的数据库运行 [001_store_depot.sql](001_store_depot.sql)。新安装也在基础表创建后运行此增量脚本。不要在存量数据库重新运行首次安装脚本。应用启动不自动执行迁移。
3. 先部署后端再部署前端。使用租户管理员进入仓库管理，打开“门店与仓库”。选择“新建门店”，填写本租户唯一编码、名称及授权仓库。已有门店可以追加未归属仓库。首次绑定前核实实际归属，暂不选择总部核算仓或总部实物仓。
4. 现有仓库不会按名称自动归店。归属关系保存操作人和时间。仓库停用或用户权限收回后，选项中不再显示该仓库，历史绑定不释放。若需撤回本版，回退应用版本并保留新增两张表以供核对。

## 接口与验收

- GET /MJERP-boot/storeDepot/options 返回 stores 和 depots。管理员可见本租户启用门店和本人有权操作的启用仓库。普通人员只返回有权使用且已绑定启用门店的仓库与对应门店。仓库权限沿用既有系统参数。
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

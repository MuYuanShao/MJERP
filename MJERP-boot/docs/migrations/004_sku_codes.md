# SKU、多包装及统一编码 · REQ-044～047

## 数据升级

本批需要数据库、前端和后端一起升级。先在业务库副本完成核对，安排停写窗口并备份。不要在存量库重新运行首次安装脚本。下列 SQL 使用 MySQL 客户端的 DELIMITER 和触发器语法。测试版本为 MySQL 8.4。

1. 确认 001 至 003 已应用。先执行下方只读预检，重复条码及重复规格包装必须经业务人员核对，不能自动合并、丢弃或改号。多属性商品须按规格核对每个包装，尤其留意旧导入数据中缺少规格的副单位行。
2. 执行 [004_sku_codes.sql](004_sku_codes.sql)，新增规则、计数器、已发码记录、档案编码、包装用途及统一条码注册表。
3. 执行 [005_barcode_registry.sql](005_barcode_registry.sql)。第一次登记原主条码，后续由 INSERT、UPDATE 和 DELETE 触发器维护同租户唯一性，覆盖旧接口和 Excel 导入。需要创建触发器权限。低于 8.0.29 的 MySQL 不支持 CREATE TRIGGER IF NOT EXISTS，需在验证无同名触发器后将这三处改为 CREATE TRIGGER，仅执行一次。不可忽略迁移错误。
4. 执行 [006_sku_integrity.sql](006_sku_integrity.sql)。新增单据换算率快照及有效业务号和规格包装的唯一索引。索引建立可能锁表。执行后检查索引和三个触发器，复核有效主码和注册表一致后再放开写入。
5. 构建前端时安装 package.json 声明的 JsBarcode。部署后核对旧单据操作量、单位和基础量。旧单不回填换算率，不依据新换算率重写原库存。若需要回退，先停止写入并核对新产生的多包装业务，旧版本无法识别辅助码及跨包装的 SKU 库存，避免直接回切旧应用。

~~~sql
SELECT tenant_id, TRIM(bar_code) AS code, COUNT(*) AS hits
FROM jsh_material_extend
WHERE COALESCE(delete_flag,'0')='0' AND TRIM(bar_code)<>''
GROUP BY tenant_id, TRIM(bar_code) HAVING COUNT(*)>1;

SELECT tenant_id, material_id, TRIM(sku), commodity_unit, COUNT(*)
FROM jsh_material_extend
WHERE COALESCE(delete_flag,'0')='0' AND TRIM(sku)<>''
GROUP BY tenant_id, material_id, TRIM(sku), commodity_unit HAVING COUNT(*)>1;

SELECT tenant_id,TRIM(number),COUNT(*) FROM jsh_depot_head
WHERE COALESCE(delete_flag,'0')='0' AND TRIM(number)<>''
GROUP BY tenant_id,TRIM(number) HAVING COUNT(*)>1;

SELECT tenant_id,TRIM(bill_no),COUNT(*) FROM jsh_account_head
WHERE COALESCE(delete_flag,'0')='0' AND TRIM(bill_no)<>''
GROUP BY tenant_id,TRIM(bill_no) HAVING COUNT(*)>1;

-- 迁移后核对未登记的主码，期望为零
SELECT COUNT(*) FROM jsh_material_extend e
LEFT JOIN jsh_sku_barcode b ON e.tenant_id=b.tenant_id AND e.id=b.extend_id AND b.is_alias=0
WHERE COALESCE(e.delete_flag,'0')='0' AND e.tenant_id IS NOT NULL AND TRIM(e.bar_code)<>'' AND b.code IS NULL;
~~~

## 业务使用

- 多单位新增界面支持按基础单位或按上一级录入。沿用基本单位加最多三个副单位，按上级录入时先算出各层到基础单位的比例并持久化。例：瓶、提、箱、托依次按 6、4、50 录入，最终对应 1、6、24、1200 瓶。当前单位比例沿用三位小数，明细基础量六位，超出精度会拒绝。
- 商品资料选定多单位和多属性值，按规格和单位生成条码行。每行可单独维护价格。已有条码不自动重编，保留前导零。规格、包装单位相同的多个识别码通过辅助码维护。旧 Excel 模板只涵盖基本单位及首个副单位，更多层级和辅助码请在商品页面操作。
- 商品列表 → 包装条码。可按规格独立选定采购、零售与盘点单位，默认最大包装采购、基本单位零售和盘点。租户管理员可为单位输入辅助条码，回车后保存。选择包装码或零售码可预览并通过浏览器打印单个 Code128 条码，非 Code128 可编码字符会提示。此处不包含整套价格标签模板和打印队列。
- 扫码按实际条码对应单位入单，不强制替换为默认采购单位。辅助码解析到同一条码行，不作为序列号。单码查询返回零售主码、零售单位和本次包装对应的零售数量。库存出入按基础量，同一商品同一规格下的不同包装合并，规格不同分别统计。跨门店独立成本及价格体系由后续批次实现。
- 商品列表 → 编码规则与档案。租户管理员为商品、SKU、内部条码、门店、仓库、供应商、库存及财务单据设置前缀、日期段、重置周期及流水长度。档案赋码页支持对已保存的商品、SKU、实物或核算仓库、供应商选择自动或手工赋码，已赋码保留。门店在创建时选择自动编码或手工录入。
- 自动发码按企业和对象隔离，使用服务端日期，按日、月、年重置时必须配置同等或更细日期。单据保留原业务类别前缀。未带类型的旧取号接口保持原逻辑。规则变更只影响后续发号，取号后取消可产生跳号，不回收已发号码。
- 业务条码与档案编码分别管理，档案编码不直接替代商品扫码值。Code128 预览测试须用真实标签纸、目标打印机与扫码设备复核。

## 回归测试

在 MJERP-boot 运行 mvn.cmd -Dtest=SkuCodesTest test。另需用真实门店账号核对旧商品编辑、多口味入库、整箱与辅助码连续扫描、调拨后查库存及导出。对照有流水的旧商品更改包装比例前后的历史单据，核对实际库存与金额。并发取号、跨租户冲突及主辅条码唯一性应在试点库复核。

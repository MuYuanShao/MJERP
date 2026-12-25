# MJERP 需求差距分析报告

**设计阶段 02 · 基线 8036b128 · 2026-12-23**　[PRD V1.0](README.md) · [可筛选阅读版](GAP-ANALYSIS.html) · [固定版本源码](https://github.com/MuYuanShao/MJERP/tree/8036b128854b78168a9cc91cd959fd34f6bfce91)

> **2026-12-24 复核更新：** 本报告的逐项证据链接仍固定在上述 8036b128 基线，以免链接失效；分类统计（51 需改造 / 49 全新开发）仍是该基线的静态结论，尚未逐项重新判定。当前 `main` 已推进到 7f5bc98a，另加本次工作区改动：REQ-001 门店直收采购/总仓自动调拨（迁移 007）纳入租户级开关 `jsh_system_config.store_purchase_flag`，默认关闭（迁移 008）；REQ-013 门店独立移动加权平均成本已按“门店（绑定仓库共享）+ SKU”实现（`StoreSkuCostService`、`jsh_store_sku_cost`），并有单元测试覆盖；REQ-038/039 岗位授权、REQ-044–047 SKU 多包装与统一编码/主辅条码已在 003–006 中落地。13 项部分落地清单见 [PRD与项目偏移检查-20261224.md](../docs/PRD与项目偏移检查-20261224.md)。

> **2026-12-25 逐项复核增量：** 在 `7f5bc98a` 与 2026-12-24 工作区改动基础上，下列 16 项由原“未实现/需改造”调整为**部分实现**（仍不满足整项 PRD 验收）：REQ-001、REQ-002、REQ-003、REQ-004、REQ-006、REQ-008、REQ-011、REQ-013、REQ-038、REQ-039、REQ-040、REQ-041、REQ-044、REQ-045、REQ-046、REQ-047（其中 REQ-002/004 为全新开发，其余为需改造）。按 100 项完整验收口径重新统计：**0 项可直接验收，16 项部分实现，84 项未实现**；51/49 的原始分类仍作为 8036b128 基线说明保留，各“需改造/全新开发”状态仅代表原分类，不再等同于当前实现程度。2026-12-25 已执行门店直收采购真实数据端到端验收（36/36 通过，覆盖 U01 的库存/金额/故障注入回滚重试部分及 U09 的部分岗位越权场景），详见 [验收证据-门店直收采购E2E-20261225.md](../docs/验收证据-门店直收采购E2E-20261225.md)；另完成门店价格与商品标签基础能力 API E2E 67/67 与 UI 冒烟 14/14 通过，覆盖 REQ-002/003/004 的门店价优先/生效时间、按门店+SKU 定价、多仓共享价、零售单位换算默认张数、标签模板与打印历史、缺项提示和岗位权限边界，详见 [验收证据-门店价格与标签E2E-20261225.md](../docs/验收证据-门店价格与标签E2E-20261225.md)；U01 其余场景及 U02–U10 尚未执行。各项剩余差距仍见 [PRD与项目偏移检查-20261224.md](../docs/PRD与项目偏移检查-20261224.md) 第三节。

## 结论与优先决策

现有采购、库存、往来和权限模块值得保留。建议先验证一条有批次的采购直送业务，从一笔门店验收追到总仓中转、门店独立成本、供应商应付和门店内部往来。今天直接把采购入库与调拨两个接口串起来，仍无法隔离门店成本、保留在途或保证批次贯通。

按100项完整验收范围，**51项需改造，49项需全新开发核心业务，0项有足够证据按整项直接验收，0项仅靠配置衔接即可覆盖**。每项包含多条约束。例如已有同仓校验及双仓更新，但REQ-014还要求识别同店、贯通批次并避免成本重算。不能把两个子功能的存在换算为整项完成。统计不代表工作量、代码复用率或上线完成率。

建议把首批投入放在门店与SKU维度、库存记账、单据重复提交保护及开放期间校验。外部插件先核实版本再估工。打印设备选型、财务接口样例与配方事件对照可同步准备。

## 口径与证据范围

| 主分类 | 判定标准 | 如何使用 |
| --- | --- | --- |
| 已有 | 现有实现覆盖该条核心路径及约束，未发现必要改动 | 保留并回归。下表另列已实现的子功能。 |
| 可复用 | 整项可以沿用已有业务规则，仅需装配、配置或适配 | 端到端验证配置。可借用组件不等于整项可复用。 |
| 需改造 | 已有相同领域的核心处理路径，必须改变规则、模型或入口 | 保留入口，核对迁移与回归影响。 |
| 全新开发 | 仓内未识别到目标业务的核心处理路径或独立状态记录 | 建立缺失部分，可复用基础设施。若部署插件已覆盖则重新分类。 |

按同一提交读取 product/part1.md 至 part5.md，以每项场景、规则及验收为边界。比对前端页面、共享逻辑、接口、Java服务、Mapper XML、初始化SQL及插件调用。基线含141个视图目录下的Vue文件、30个控制器、31个服务文件与30个扩展Mapper XML，数量表示检索范围。逐项证据指向该提交的文件行，点击需有仓库访问权限。全新项链接为最接近的现有实现或数据入口，缺口依据相关调用、表结构及领域检索综合判断。

本次为静态分析。没有调用生产系统、执行数据库迁移、安装商业插件或开展业务联调。仓内初始化脚本不能代表现场库结构，未纳入版本控制的插件、云备份、操作系统任务、外设驱动及真实接口能力需要单独验证。下文验收均为拟执行用例。资质、税额、审批金额和硬件参数沿用PRD待定边界。

## 七阶段覆盖矩阵

| 范围 | 主题 | 已有 | 可复用 | 需改造 | 全新开发 |
| --- | --- | --- | --- | --- | --- |
| 001–023 | 库存、调拨、定价与结账 | 0 | 0 | 12 | 11 |
| 024–030 | 供应商、采购与付款 | 0 | 0 | 6 | 1 |
| 031–042 | 发票、流程、授权与财务接口 | 0 | 0 | 6 | 6 |
| 043–056 | 商品、补货及报表 | 0 | 0 | 13 | 1 |
| 057–065 | 配方与赠品 | 0 | 0 | 3 | 6 |
| 066–075 | 材料利用效率 | 0 | 0 | 0 | 10 |
| 076–100 | 启账、终端、协同及运维 | 0 | 0 | 11 | 14 |
| **合计** | **100项** | 0 | 0 | 51 | 49 |

## 现有子功能与复用边界

这些是可单独验证的较小能力，已包含在对应REQ中，不重复计数。已有表示源码里找到具体业务动作，可复用表示能将某个组件用于新场景。

| 分类 | 能力与证据 | 适用编号 | 复用前检查 |
| --- | --- | --- | --- |
| 已有 | 订单多次关联入库 [PurchaseInModal.vue:59](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L59) [DepotItemService.java:555](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L555) | 001、027、065 | 保留原单进度，新增门店和赠品独立分配。 |
| 已有 | 调入调出同仓判断 [DepotItemService.java:631](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L631) | 007、014 | 同仓与同店不同仓分开判断。 |
| 已有 | 基础量换算 [DepotItemService.java:534](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L534) | 002、045、058 | 保留历史比例和小数精度。 |
| 已有 | 批次库存筛选与按效期排序 [DepotItemService.java:1399](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1399) [DepotItemMapperEx.xml:1062](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/resources/mapper_xml/DepotItemMapperEx.xml#L1062) | 048、050 | 确认未过期可用量足够并支持跨批分配。 |
| 已有 | 安全库存查询与导出 [StockWarningReport.vue:169](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L169) [StockWarningReport.vue:253](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L253) | 051、052 | 现有仓库阈值不直接等于门店目标库存。 |
| 已有 | 审核与反审核接口 [DepotHeadController.java:179](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/DepotHeadController.java#L179) [AccountHeadController.java:100](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/AccountHeadController.java#L100) | 035、037、093 | 核对工作流终审回调和自审限制。 |
| 已有 | 消息全部已读 [MsgController.java:222](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MsgController.java#L222) | 085、087 | 保持已读与业务办结分离。 |
| 已有 | 商品扩展条码重复检查 [MaterialExtendService.java:267](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L267) | 046、047 | 另测并发写入及租户内唯一性。 |
| 可复用 | 当前用户可选仓库 [DepotService.java:315](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotService.java#L315) | 006、038、091 | 限制可写范围，目的仓可选不代表可读全部库存。 |
| 可复用 | 单据扫码回车处理 [BillModalMixin.js:1021](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1021) | 090、091 | 适配连续扫描、撤销、摄像头与断网。 |
| 可复用 | 价格屏蔽规则 [RoleService.java:257](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/RoleService.java#L257) [RoleService.java:281](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/RoleService.java#L281) | 040、055、082 | 复用授权判断并补齐接口、导出、重印全路径。 |
| 可复用 | 上传弹窗与附件入口 [ImportFileModal.vue:30](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/ImportFileModal.vue#L30) [SystemConfigController.java:198](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L198) | 031、077、097 | 增加业务文件校验、逐行反馈与原单授权。 |
| 可复用 | 工作流发起适配 [WorkflowIframe.vue:80](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/WorkflowIframe.vue#L80) | 035–037 | 插件版本、回调及权限未证实。 |
| 可复用 | 存量报表时间查询和钻取 [MaterialDepotStockListWithTime.vue:106](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/MaterialDepotStockListWithTime.vue#L106) | 055、069 | 实耗由实盘独立取得，不能把账面库存当实盘。 |
| 可复用 | 消息写入和调度入口 [MsgService.java:104](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MsgService.java#L104) [ErpApplication.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/ErpApplication.java#L18) | 075、086、088、099 | 调度注解并不提供任务监控、互斥与重试。 |

## 优先处理的源码冲突

| 风险 | 已观察的约束 | 设计与回归要求 |
| --- | --- | --- |
| 商品成本串店 | [DepotItemService.java:1170](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1170) 查询传入空仓库范围，[MaterialCurrentStockMapperEx.xml:26](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/resources/mapper_xml/MaterialCurrentStockMapperEx.xml#L26) 按商品更新价格。[jsh_erp.sql:454](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L454) 的实时表没有单独的门店和SKU列。 | 先建立仓库归店与SKU映射。成本按租户、核算单位、SKU隔离，实物按仓库、SKU、批次，验证A店变价时B店不动。 |
| SKU与包装冲突 | [MaterialModal.vue:163](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L163) 明示多属性只支持单单位。[jsh_erp.sql:951](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L951) 换算率3位，[DepotItemService.java:1240](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1240) 均价计算有4位舍入。 | 不可只放开前端控件。先清理扩展行歧义，再同时修改精度、导入、计算与显示。 |
| 批号链路被拦截 | [DepotItemService.java:437](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L437) 同段限制组拆、调拨和盘点。 | 按业务拆分校验，批次跟随中转与在途。保留序列号原限制直至另有范围确认。 |
| 禁负库存受开关影响 | [DepotHeadService.java:786](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L786) 与 [DepotItemService.java:679](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L679) 的出入库管理分支对采购退货存在跳过检查的路径。 | 在实际库存生效点统一校验，覆盖保存即审、普通审核、并发、反审核与外部重放。 |
| 赠品成本可能失真 | [DepotItemService.java:1226](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1226) 成本回放同时要求基础量、金额非零。 | 分开结算额与分摊成本，核对零额赠品是否进入成本分母。历史重算先做影子核对。 |
| 误把消息接收当推送已启用 | [HeaderNotice.vue:82](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/HeaderNotice.vue#L82) 注释了初始化调用，[HeaderNotice.vue:159](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/HeaderNotice.vue#L159) 仍有构造逻辑。 | 验证服务是否实际推送、断线如何补拉以及通知和待办是否独立。 |

## 外部能力核验与五项决策落点

| 事项 | 当前依据 | 排期前应取得的结果 |
| --- | --- | --- |
| 插件 | [PluginConfiguration.java:63](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/config/PluginConfiguration.java#L63) 声明插件入口，[SystemConfigList.vue:337](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L337)、[SystemConfigList.vue:345](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L345)、[SystemConfigList.vue:350](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L350) 分别检测 workflow、stock-check、produce。[LogCostFilter.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/filter/LogCostFilter.java#L18) 提及总账凭证PDF。 | 收集插件版本与授权清单，用会签、分时盲盘、配方换版、凭证防重四组样例核验。能覆盖时下调对应开发范围。 |
| D1 云端与企业本地副本 | [SystemConfigController.java:197](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L197) 只证明附件存储分支。 | 核对实际备份任务和企业本地副本，用隔离恢复验证库存余额、附件和权限。 |
| D2 保留多租户 | [TenantConfig.java:30](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/config/TenantConfig.java#L30) 有租户解析，[Depot.java:26](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/Depot.java#L26) 有租户字段。 | 当前企业启用一个租户，另用隔离测试租户验证新表、报表、任务和导入不串数据。 |
| D3 营业日 | [MaterialDepotStockListWithTime.vue:106](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/MaterialDepotStockListWithTime.vue#L106) 接收时间范围，未见按门店切日的统一边界。 | 总部默认、门店覆盖，保存事件时间和营业日，跨午夜补传不改已结期间。 |
| D4 隐藏原模块 | [IndexChart.vue:5](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L5) 与 [DepotHeadService.java:532](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L532) 仍有销售指标和会员逻辑。 | 隐藏菜单并限制服务端操作，保留历史读取，不能误关组拆及外部库存接收。 |
| D5 延续技术栈 | [Analysis.vue:8](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/Analysis.vue#L8)、[BillModalMixin.js:1021](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1021) 有现成工作台及单据逻辑。 | 保留Vue与Java主栈。先做采购验收PC与H5样板，真机验证扫码、打印与离线冲突。 |

## 实施顺序及验收门槛

以下批次是依赖建议，不代表需求优先级变更。每项只标主要交付批次，跨批基础能力必须提前预研。审批插件、批次插件、终端设备和财务接口需在第一批核验。期间锁、审计、备份和核对从第一批开始设计，末批完成综合演练。

| 批次 | 主交付项 | 先决条件与并行工作 | 放行样例 |
| --- | --- | --- | --- |
| 01 基础模型 | 20 | 组织权限、门店营业日、SKU包装、通用审批与接口身份并行。明确旧档映射。 | 两店同码拥有独立权限，单位换算可回溯，无权人员无法导出成本。 |
| 02 库存与期初 | 14 | 先验证成本余额与库存流水，再做动态盘点、FEFO与初始化。财务期初先用样例，不提前正式启账。 | 同店双仓共享均价，不同店不串价，盘点期间出库不被覆盖。 |
| 03 采购与调拨 | 16 | 确认税额计价和跨月往来时点，贯通供应商、赠品、退货、总仓中转与在途。 | PRD U01–U03的库存与金额部分通过。中转故障无残留，应付和原单只计一次。 |
| 04 票款、商品与耗料 | 24 | 票款凭证、标签与调价、制作事件及标准配方三条工作线并行。 | U05、U06、U10核心链路可复核，缺料整笔待处理，重试无重复入账。 |
| 05 分析与交付 | 26 | 依赖可复核的流水与实盘，再接入分析、移动工作台、运维及正式启账演练。 | 完整重跑U01–U10，覆盖离线竞态、跨月结转、数据恢复与消息升级。 |

## 数据迁移与待决项

1. 先只读提取旧商品扩展、单位、仓库、批次、价格与历史流水。对一条扩展同时代表包装和规格、仓库没有所属门店、重复码和缺成本分别出具清单。不得按仓名猜门店。
2. 以试点门店和同一截止时点复算基础量、库存金额、期初应付和内部往来。逐仓、逐店、逐SKU核对，保留原始数和差异原因。历史缺乏门店成本证据时由财务确认期初分配，禁止复制全局均价掩盖差额。
3. 新旧报表并行对数，隔离回放采购直送、部分收货、逆向退货、整杯取消、调价换标和结账。迁移使用独立增量方案，首次安装SQL不可直接覆盖存量库。失衡时暂停切换，保留旧账与外部事件，核对后再恢复。
4. 财务确定在途经济归属、内部往来时点、税额与尾差、无成本商品计价及凭证映射。运营确定替换编码、制作事件标识、迟到处理和盘点边界。外部仅有日汇总且无事件对应关系时，不可与逐笔文件直接混合扣账。

## 逐项分析

下列条目均按原始编号归档，批次表示上表的建议交付顺序。每项回归要点用于检验主要风险，需与PRD原验收条件合并执行。源码链接固定在本次基线，后续改名或行号变化不影响回查。

## 001–023 库存、调拨、定价与结账

### REQ-001 统一采购入库及自动调拨

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L1)

- **已有依据** 采购入库可关联订单，明细直接指定仓库
- **可复用** 入库表单、订单关联与审核
- **开发差距** 锁定核算总仓，另选授权收货仓，生效时原子生成关联调拨并防重，按本批实际分摊成本中转，不套用总仓历史均价
- **回归要点** 直送100件总仓净零，门店增100，失败整笔回滚
- **源码** [PurchaseInModal.vue:276](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L276) · [DepotHeadService.java:473](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L473) · [PurchaseInModal.vue:59](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L59)

### REQ-002 商品码打印及零售单位换算

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L9)

- **已有依据** 入库明细可勾选并含条码，现有打印入口面向单据
- **可复用** 选中行、条码与单位资料
- **开发差距** 实现共用标签弹窗、按零售单位换算、收货店取价、改量及补打
- **回归要点** 10箱折240瓶，改打245张仅提示且不改库存
- **源码** [PurchaseInModal.vue:72](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L72) · [PurchaseInModal.vue:279](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L279) · [MaterialExtend.java:13](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/MaterialExtend.java#L13)

### REQ-003 总部统一定价及门店差异化定价

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L17)

- **已有依据** 商品扩展行保存条码、单位及零售价，未按门店定价
- **可复用** 商品档案零售价作为总部默认价
- **开发差距** 增加门店SKU单位价格、有效期和继承查询，恢复总部价并供标签调用
- **回归要点** 同店多仓同价，跨店按收货方价格，缺价阻止该行打印
- **源码** [MaterialExtend.java:19](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/MaterialExtend.java#L19) · [BatchSetPriceModal.vue:72](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/BatchSetPriceModal.vue#L72)

### REQ-004 商品标签模板管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L25)

- **已有依据** 现有单据打印以iframe承载，无完整商品标签模板生命周期
- **可复用** 打印入口和档案条码
- **开发差距** 建设可视化模板发布、条码渲染、设备配置、预览及多入口打印履历
- **回归要点** 不同工作站互不覆盖，标签扫码匹配单位，可追溯补打
- **源码** [BillPrintProIframe.vue:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/dialog/BillPrintProIframe.vue#L18) · [MaterialExtend.java:11](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/MaterialExtend.java#L11)

### REQ-005 商品调价管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L33)

- **已有依据** 商品批量设置弹窗向父组件返回价格与类型
- **可复用** 批量设置价格控件
- **开发差距** 新增调价单、审批、定时发布、门店实际价格差异计算、换标派单及确认
- **回归要点** 定时任务重试不重复派发，价格未变店不派单，打印后仍待换标确认
- **源码** [BatchSetPriceModal.vue:72](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/BatchSetPriceModal.vue#L72) · [BatchSetPriceModal.vue:91](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/BatchSetPriceModal.vue#L91)

### REQ-006 一店多仓组织架构

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L41)

- **已有依据** 仓库有租户、默认标记及当前用户仓库查询，未绑定核算门店
- **可复用** 仓库档案与仓库授权查询
- **开发差距** 增加门店归属、总仓角色及历史映射，按租户和门店校验仓库范围
- **回归要点** 同店两仓分别80和20件，汇总100件，越权提交被拒绝
- **源码** [Depot.java:26](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/Depot.java#L26) · [DepotService.java:315](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotService.java#L315)

### REQ-007 跨门店调拨必须经过总仓

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L49)

- **已有依据** 调拨单选调入仓并联动两仓库存，批号及序列号商品受限
- **可复用** 调拨主单、双方仓库、调拨明细报表
- **开发差距** 按归属识别跨店，拆分发货、中转和收货，保护关联单及批次，保持中转成本。总仓免人工审批，失败整笔回滚，不计采购额
- **回归要点** 发100件总仓一进一出，收货前目标仓不增库，重放不重复发货
- **源码** [AllocationOutModal.vue:167](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AllocationOutModal.vue#L167) · [DepotItemService.java:444](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L444) · [DepotItemService.java:1155](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1155)

### REQ-008 门店独立核算及内部往来

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L57)

- **已有依据** 往来报表面向供应商，调拨明细仅展示仓库流向
- **可复用** 往来查询和调拨业务编号
- **开发差距** 建立总部与门店双边往来明细、冲销及逐店对账，确认跨期记账时点，分批及跨月在途确认时点由财务定稿
- **回归要点** 完成跨店100件每件10元，两段各1000元镜像平衡，无供应商新增应付
- **源码** [VendorAccount.vue:11](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/VendorAccount.vue#L11) · [AllocationDetail.vue:251](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/AllocationDetail.vue#L251)

### REQ-009 在途库存及收货确认

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L65)

- **已有依据** 调拨直接更新两仓，未见独立在途余额或到货验收
- **可复用** 调出调入仓及库存更新函数
- **开发差距** 建设发货在途台账、分批验收及跨期结转，锁定原批次与成本
- **回归要点** 12月发100件，次月收60余40，重试不减在途，超收转异常
- **源码** [DepotItemService.java:1153](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1153) · [DepotItemService.java:1155](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1155)

### REQ-010 调拨差异管理及责任认定

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L73)

- **已有依据** 可查调拨数量及仓库，缺差异认定流程
- **可复用** 调拨明细与来源单号
- **开发差距** 新增差异行、举证、责任认定、审批及处置，区分破损保管和可用库存
- **回归要点** 发100收正常95，破损3丢失2独立追溯，未处置不允许抹平
- **源码** [AllocationDetail.vue:361](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/AllocationDetail.vue#L361) · [DepotItemService.java:635](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L635)

### REQ-011 按库存成本价内部结算

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L81)

- **已有依据** 调拨表单有单价，当前成本按商品更新
- **可复用** 调拨数量、现存成本计算及明细
- **开发差距** 锁定调出门店发货成本，贯穿中转、在途和调入，隔离总仓原均价及零售价
- **回归要点** 调出成本10元，100件两段各1000元，总仓原均价8元不变
- **源码** [AllocationOutModal.vue:173](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AllocationOutModal.vue#L173) · [DepotItemService.java:1176](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1176)

### REQ-012 ERP业务范围排除销售业务

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L89)

- **已有依据** 初始化菜单包含零售出库，单据业务有零售会员预收款逻辑
- **可复用** 菜单权限与既有业务类型
- **开发差距** 保留历史代码，配置模块开关并在菜单、路由和服务端限制销售交易入口，保留外部库存事件处理
- **回归要点** 无销售金额及会员数据仍能同步，直接调用销售制单被拒
- **源码** [jsh_erp.sql:277](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L277) · [DepotHeadService.java:532](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L532)

### REQ-013 门店独立移动加权平均成本

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L97)

- **已有依据** 按商品回放明细计算移动均价，以商品ID更新库存单价
- **可复用** 移动平均计算函数、库存成本流水
- **开发差距** 按门店及SKU重建余额，统一基础量及精度，排除中转与同店移库，支持历史重算
- **回归要点** 100件10元再入100件12元，出50件余1650元，其他店均价不变
- **源码** [DepotItemService.java:1170](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1170) · [MaterialCurrentStockMapperEx.xml:24](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/resources/mapper_xml/MaterialCurrentStockMapperEx.xml#L24) · [DepotItemService.java:1176](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1176) · [MaterialCurrentStockMapperEx.xml:26](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/resources/mapper_xml/MaterialCurrentStockMapperEx.xml#L26)

### REQ-014 门店内部仓库直接调拨

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L105)

- **已有依据** 两仓调拨校验同仓并更新双方库存，批号受限
- **可复用** 现有双仓调拨路径和同仓校验
- **开发差距** 补同店归属判定和双方授权，支持批次移库，绕过中转、内部往来及成本重算
- **回归要点** 两仓500与200件转100后为400与300，店总额不变，同仓拒绝
- **源码** [DepotItemService.java:631](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L631) · [DepotItemService.java:1155](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1155) · [DepotItemService.java:444](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L444)

### REQ-015 外部系统API同步及Excel导入

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L113)

- **已有依据** 其它出库支持导入明细，零售有本地单据，缺跨渠道统一事件接收
- **可复用** 明细解析和出库处理
- **开发差距** 建设API及Excel共用映射、防重、冲突及异常重试，按制作状态展开配方，保留外部业务时间
- **回归要点** API扣10后同事件Excel不再扣，变更为12进入冲突，未知条码可更正重试
- **源码** [OtherOutModal.vue:87](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/OtherOutModal.vue#L87) · [RetailOutList.vue:157](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/RetailOutList.vue#L157)

### REQ-016 采购退货及退货成本差额

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L121)

- **已有依据** 采购退货可选择原采购入库，成本计算已有采购退货分支
- **可复用** 来源明细、退货单及欠款逻辑
- **开发差距** 校验累计可退量及赠品，生效时串联门店出库、总仓中转退货，按原价冲供应商及按成本冲内部往来
- **回归要点** 已收100退60再退41拒绝，跨期退货不改历史，已付款转退款或抵扣
- **源码** [PurchaseBackModal.vue:408](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseBackModal.vue#L408) · [DepotItemService.java:1248](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1248) · [DepotHeadService.java:1782](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L1782)

### REQ-017 禁止负库存及异常处理

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L129)

- **已有依据** 强审核和禁负库存同时开启时，出入库管理分支对采购退货跳过当前校验，不能据此保证全路径禁负库存
- **可复用** 库存余额查询与审核拦截逻辑
- **开发差距** 在所有生效路径按仓库SKU批次并发校验，外部不足整行挂起，配方整体防重重试
- **回归要点** 销售仓余20件扣25失败，后备仓不代扣，补5后仅重试成功一次。切换出入库管理并发退货仍不透支
- **源码** [DepotHeadService.java:783](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L783) · [DepotItemService.java:679](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L679)

### REQ-018 门店先结账、总部统一结账

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L137)

- **已有依据** 进销存报表展示上期、本期结存和金额，缺期间状态锁
- **可复用** 按期间查询和结存汇总
- **开发差距** 新增门店先结总部后结、本期未处理外部库存异常阻断、在途结转、快照及全入口期间控制
- **回归要点** 有本期未处理外部库存异常阻断本店与总部，正常在途可跨期，迟到数据不得改写已结账期间
- **源码** [InOutStockReport.vue:229](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/InOutStockReport.vue#L229) · [InOutStockReport.vue:235](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/InOutStockReport.vue#L235)

### REQ-019 反结账权限及操作日志

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L145)

- **已有依据** 存在通用日志写入及删除能力，缺反结账版本与授权流程
- **可复用** 操作人及租户日志信息
- **开发差距** 单独授权、必填原因、依赖期间分析、重算及重结版本留痕，隔离普通日志删除权限
- **回归要点** 无权或缺原因不能解锁，重结后可核原快照、过程及新结果
- **源码** [LogService.java:158](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/LogService.java#L158) · [LogService.java:107](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/LogService.java#L107)

### REQ-020 动态库存盘点

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L153)

- **已有依据** 已有盘点录入、复盘类型及数量计算，批号序列号商品受限
- **可复用** 复盘类型和库存变动计算。先核验stock-check插件能力
- **开发差距** 增加范围任务、快照、逐行实盘时点、批次、期间净变动及迟到事件复核
- **回归要点** 快照500净增30实盘525，后出10，审批盘亏5后余515
- **源码** [BusinessConstants.java:96](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/constants/BusinessConstants.java#L96) · [DepotItemService.java:449](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L449) · [DepotItemService.java:1042](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1042) · [SystemConfigList.vue:345](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L345)

### REQ-021 盘盈盘亏审批管理

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L161)

- **已有依据** 已有复盘数量正负变动及关联审核处理
- **可复用** 复盘差异计量与单据审核。先核验stock-check插件能力
- **开发差距** 补逐行复盘退回、原因、核价及审批后仅一次调整，审批时重验库存
- **回归要点** 成本3元盘盈3件审核后增9元，驳回不入账，重复审批不重记
- **源码** [DepotItemService.java:1138](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1138) · [DepotHeadService.java:480](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L480) · [SystemConfigList.vue:345](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L345)

### REQ-022 商品报损审批管理

**全新开发** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L169)

- **已有依据** 其它出库支持仓库商品录入，无独立报损单流程
- **可复用** 其它出库表单与库存校验
- **开发差距** 新增独立报损原因、凭证、批次、审批、成本流水、汇总及来源差异防重
- **回归要点** 申报10件审批时余8件拒扣，库存充足且成本3元时损失30元
- **源码** [OtherOutModal.vue:190](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/OtherOutModal.vue#L190) · [DepotHeadService.java:783](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L783)

### REQ-023 总部统一承担采购退货成本差额

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part1.md#L177)

- **已有依据** 退货成本分支使用退货金额，欠款支持退货负数，未见总部差额账
- **可复用** 退货明细及单据关联关系
- **开发差距** 新增同口径退货成本与原价结算差额记录，由总部归集收益损失并关联冲销
- **回归要点** 原价10元退100件，现成本12元损失200元、8元收益200元，由总部承担
- **源码** [DepotItemService.java:1250](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1250) · [DepotHeadService.java:1782](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L1782)

## 024–030 供应商、采购与付款

### REQ-024 供应商档案管理

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L1)

- **已有依据** 供应商表单已有税号、税率及一组开户行和账号，服务可检索供应商
- **可复用** 供应商主键、税务字段及查询
- **开发差距** 补总部维护与门店授权、分类合同资质、供货周期、账期到期提醒，多账户变更审批及历史
- **回归要点** 未审账号不可支付，未授权门店不可选，入库后10天账期按日校验
- **源码** [VendorModal.vue:69](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/VendorModal.vue#L69) · [VendorModal.vue:84](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/VendorModal.vue#L84) · [SupplierService.java:311](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L311)

### REQ-025 供应商商品及供货价格管理

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L9)

- **已有依据** 商品档案可导入采购价，扩展资料有价格更新入口，未见供应商商品协议价关系
- **可复用** 商品参考采购价及供应商检索
- **开发差距** 新增多供应商与采购单位关联、默认供应商、协议有效期、历史比价与导入，按协议、供货、最近、参考、手工顺序取价并检测超价
- **回归要点** 切换供应商清除原报价，过期协议回退供货价，缺价提示录入
- **源码** [MaterialService.java:669](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L669) · [MaterialExtendService.java:198](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L198) · [SupplierService.java:311](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L311)

### REQ-026 门店请购管理

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L17)

- **已有依据** 有请购明细及请购转采购订单，支持分批多次关联并更新来源状态
- **可复用** 请购单、关联请购单号和已采购数量
- **开发差距** 增加门店收货仓、期望日期、负责人审批及多店汇总分配，按可用库存、在途、未发货量去重生成建议
- **回归要点** 两店30及50箱只下单50箱后剩30箱，不重复占用已分配行
- **源码** [PurchaseApplyModal.vue:180](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseApplyModal.vue#L180) · [PurchaseOrderModal.vue:59](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseOrderModal.vue#L59) · [DepotItemService.java:751](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L751)

### REQ-027 采购订单管理

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L25)

- **已有依据** 采购订单含订金、税额及已采购量，入库支持订单多次关联并检查超量、更新完成状态
- **可复用** 订单明细、分批入库与关联状态
- **开发差距** 按行指定收货门店仓库并限制可见性，区分自主及集中采购，补无订单原因和权限、超量专项审批、关闭余量及总仓过账
- **回归要点** 订100分收60及30余10，再收11须批准，关闭后保留已收和应付
- **源码** [PurchaseOrderModal.vue:159](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseOrderModal.vue#L159) · [PurchaseInModal.vue:59](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L59) · [DepotItemService.java:548](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L548) · [DepotItemService.java:727](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L727)

### REQ-028 供应商应付账款管理

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L33)

- **已有依据** 已按供应商统计期初、采购欠款、退货、付款及期末应付，支持欠款详情
- **可复用** 欠款计算、付款关联和供应商报表
- **开发差距** 将总部供应商应付与门店内部往来分账，按生效事件入账，补逐单到期、预付抵扣、逾期与账龄明细
- **回归要点** 期初5000加入库18000减退货2000、核销10000和抵扣3000余8000，重复核销不减账
- **源码** [SupplierService.java:129](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L129) · [VendorAccount.vue:113](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/VendorAccount.vue#L113) · [AccountItemService.java:160](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/AccountItemService.java#L160)

### REQ-029 供应商对账管理

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L41)

- **已有依据** 有供应商欠款查询和供应商对账列表导出，未见持久化对账确认与占用流程
- **可复用** 供应商期间对账数据、明细及导出
- **开发差距** 新增对账单与部分确认分配、差异及附件，常规付款限定已确认未结金额，现结及预付例外仍检查收票条件
- **回归要点** 净额16000仅确认12000时剩4000不能用于常规付款，同一金额不可重复确认
- **源码** [VendorAccount.vue:200](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/VendorAccount.vue#L200) · [DepotHeadService.java:1658](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L1658)

### REQ-030 财务付款管理

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L49)

- **已有依据** 付款单选择供应商待付款及付款账户，财务明细按业务单关联并更新欠款，收预付款分支针对会员
- **可复用** 付款单、资金账户、单据欠款回写
- **开发差距** 拆分申请占用、审批、实际付款登记和核销，补供应商预付抵扣、退款、合并与部分付款、按到期顺序分配和回单防重
- **回归要点** 欠款10000已占6000再申请5000应拒绝，付款失败不冲账，重复回单不重复记账
- **源码** [MoneyOutModal.vue:93](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/financial/modules/MoneyOutModal.vue#L93) · [AccountItemService.java:130](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/AccountItemService.java#L130) · [AccountItemService.java:160](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/AccountItemService.java#L160) · [AccountHeadService.java:339](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/AccountHeadService.java#L339)

## 031–042 发票、流程、授权与财务接口

### REQ-031 采购发票登记管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L57)

- **已有依据** 文件上传允许invoice目录，采购入库支持附件，仓库未见独立发票登记及审核实体
- **可复用** 通用附件入口和采购税额字段
- **开发差距** 新增发票主从表、票号查重、红蓝票、多税率、Excel与附件、独立审核和收票状态，接入供应商先票后款条件
- **回归要点** 票先到可登记不增加应付或库存，重复票号提示，先票后款时阻止未收票付款
- **源码** [SystemConfigController.java:194](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L194) · [PurchaseInModal.vue:182](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L182) · [PurchaseInModal.vue:304](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L304)

### REQ-032 发票与采购入库关联管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L65)

- **已有依据** 采购入库和采购退货可关联业务单号，未见发票与单据分配金额模型
- **可复用** 采购与退货单标识、价税合计
- **开发差距** 新增多票多单分配记录、红票关联退货、双方可分配余额校验、授权解除与日志，支持开放期关联历史业务
- **回归要点** 万元票分配6000及4000后再配1元被拒，不同供应商禁止关联，解除恢复额度
- **源码** [PurchaseBackModal.vue:55](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseBackModal.vue#L55) · [PurchaseInModal.vue:306](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L306) · [DepotHead.java:63](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/datasource/entities/DepotHead.java#L63)

### REQ-033 未收发票及差异管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L73)

- **已有依据** 供应商报表列示待付欠款，采购明细有价税合计，未见独立收票账龄及差异任务
- **可复用** 供应商筛选和采购退货金额来源
- **开发差距** 按采购净额和有效红蓝票关联净额计算收票状态，建立催票清单、账龄提醒、未关联余额及差异原因跟踪
- **回归要点** 万元已付款仅收票6000仍催票4000，补票后退出且不改历史库存应付
- **源码** [VendorAccount.vue:56](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/VendorAccount.vue#L56) · [PurchaseInModal.vue:306](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L306) · [SupplierService.java:132](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L132)

### REQ-034 采购含税价格及成本管理

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L81)

- **已有依据** 单据混入逻辑按含税开关计算税额，后端保存含税单价、税率、税额及价税合计
- **可复用** 价税反算、入库税额字段
- **开发差距** 默认含税录入，补供应商和商品税率取值、财务计价配置、独立库存成本金额、授权尾差及服务端校验
- **回归要点** 113元含税13%反算100元和13元，按配置分别验证入库成本，缺规则禁止过账
- **源码** [BillModalMixin.js:577](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L577) · [PurchaseInModal.vue:304](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L304) · [DepotItemService.java:643](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L643)

### REQ-035 统一审批流程中心

**全新开发** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L89)

- **已有依据** 系统已有强审核和单据审核，配置页检测workflow插件，仓库未见完整统一流程中心实现
- **可复用** 单据审核状态、发起工作流弹窗及任务提交适配，插件覆盖待核
- **开发差距** 新增按组织和业务配置的版本化流程、预览发布、会签或签与自动节点、待办及抄送，终审幂等触发业务
- **回归要点** 会签一人通过不生效，或签可推进，节点无人时提示，重复终审仅过账一次
- **源码** [SystemConfigList.vue:337](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L337) · [DepotHeadService.java:774](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L774) · [BillListMixin.js:665](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillListMixin.js#L665) · [BillModalMixin.js:1193](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1193) · [WorkflowIframe.vue:80](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/WorkflowIframe.vue#L80)

### REQ-036 金额分级审批

**全新开发** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L97)

- **已有依据** 前端依据多级审核开关和单据类型切换审核入口，财务单有金额字段，仓库未见金额区间路由
- **可复用** 业务类型判断、付款金额及多级审核配置入口
- **开发差距** 新增审批金额字段与区间边界、适用组织和角色配置，发布校验覆盖与重叠，支持试算及重提重匹配
- **回归要点** 5000与5000.01命中不同路径，两个区间均含5000时禁止发布
- **源码** [BillListMixin.js:665](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillListMixin.js#L665) · [MoneyOutModal.vue:134](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/financial/modules/MoneyOutModal.vue#L134) · [SystemConfigList.vue:140](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L140)

### REQ-037 审批操作及异常处理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L105)

- **已有依据** 页面限制已审核单据编辑删除，后端检查编辑状态并记录审核及反审核
- **可复用** 单据锁定、状态切换及审计日志
- **开发差距** 增加在审锁定、默认禁止自审、驳回理由、撤回转交、限时代理、受控批审、超时提醒和版本历史
- **回归要点** 旧在审单沿原版本，代理到期被拒，驳回无原因不能提交，重提保留两轮记录
- **源码** [BillListMixin.js:499](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillListMixin.js#L499) · [DepotHeadService.java:1345](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L1345) · [AccountHeadService.java:287](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/AccountHeadService.java#L287)

### REQ-038 组织机构及数据权限

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L113)

- **已有依据** 有组织表、角色全部及部门等数据范围，仓库服务按当前用户查询可用仓库
- **可复用** 组织树、用户仓库授权及角色范围
- **开发差距** 补可选区域、门店与多仓归属、总部核算仓和实物仓标识，分操作校验调出权限与目的地可选范围
- **回归要点** A店人员可选授权目的地但无法查询B店详情和导出，取消区域不改变仓库归属
- **源码** [jsh_erp.sql:618](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L618) · [RoleModal.vue:34](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/RoleModal.vue#L34) · [DepotService.java:315](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotService.java#L315)

### REQ-039 岗位及角色权限

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L121)

- **已有依据** 用户表单按单个角色和组织字段编辑，已有角色与按钮权限分配
- **可复用** 用户、角色、组织及授权保存
- **开发差距** 建立用户多岗位与各自组织范围绑定，预置总部、区域、门店与财务审计角色，分离制单审批付款并即时撤权
- **回归要点** 同人A店负责人和B店操作员只能审批A店，审计只读，撤权后再次请求失败
- **源码** [UserModal.vue:35](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/UserModal.vue#L35) · [UserModal.vue:157](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/UserModal.vue#L157) · [UserBusinessService.java:164](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UserBusinessService.java#L164)

### REQ-040 字段级权限管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L129)

- **已有依据** 角色价格屏蔽可多选，后台已有首页、单据、库存报表和商品价格屏蔽逻辑
- **可复用** 价格屏蔽组件及角色服务判断
- **开发差距** 细分采购供货价、成本金额、结算应付、资金、账号及附件授权，统一接口、汇总、打印、导出、移动端与附件下载控制
- **回归要点** 无成本权限用户可打印零售价，接口、汇总及Excel不泄露成本，越权附件访问被拒
- **源码** [RoleModal.vue:41](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/RoleModal.vue#L41) · [RoleService.java:257](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/RoleService.java#L257) · [RoleService.java:281](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/RoleService.java#L281)

### REQ-041 功能权限及操作日志

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L137)

- **已有依据** 角色支持按钮显示隐藏与分配，通用日志保存操作人、模块、IP、时间及状态
- **可复用** 按钮授权、权限保存及日志写入
- **开发差距** 新增无订单、超量、价格修改等操作级服务端鉴权，审计拒绝事件、导出范围、脱敏前后值及审批生效链，限制日志修改
- **回归要点** 无权限直接导出被拒且可追查，账户变更可定位申请复核生效人员，普通用户不能改日志
- **源码** [RolePushBtnModal.vue:257](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/modules/RolePushBtnModal.vue#L257) · [UserBusinessService.java:164](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UserBusinessService.java#L164) · [LogService.java:143](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/LogService.java#L143)

### REQ-042 财务凭证生成、Excel 导出及财务软件对接

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part2.md#L145)

- **已有依据** 过滤器引用总账插件凭证PDF路径，已有供应商对账导出，仓库未见完整业务凭证生成及回执链
- **可复用** 业务单据与导出基础，外部插件版本及接口待核验
- **开发差距** 新增凭证模板、科目与辅助核算映射、借贷校验、预览、Excel与接口传输、批次追踪及未知状态核实防重
- **回归要点** 映射缺失或借贷不平不得传输，Excel和接口金额相同，超时后先查状态，重复回执不重制
- **源码** [LogCostFilter.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/filter/LogCostFilter.java#L18) · [DepotHeadService.java:1658](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotHeadService.java#L1658)

## 043–056 商品、补货及报表

### REQ-043 商品基础档案管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L1)

- **已有依据** 商品表单已有品牌、规格、批号开关和单位，服务可新增商品
- **可复用** 沿用商品编辑及分类字典
- **开发差距** 引入新增/变更待审版本，区分停止采购与退市，保护历史引用
- **回归要点** 停购后原库存可盘点，新订单不可选
- **源码** [MaterialModal.vue:150](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L150) · [MaterialService.java:161](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L161)

### REQ-044 SPU/SKU 多规格商品管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L9)

- **已有依据** 界面支持多属性SKU，但明确限制多单位，实时库存表只列商品和仓库
- **可复用** 保留属性组合与扩展条码
- **开发差距** 拆开规格身份和包装身份，库存、价格和成本统一到门店SKU，迁移旧扩展行
- **回归要点** 同款两口味各能按箱收货，出库互不串量
- **源码** [MaterialModal.vue:163](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L163) · [MaterialExtendService.java:146](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L146) · [jsh_erp.sql:454](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L454)

### REQ-045 多包装单位及换算管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L17)

- **已有依据** 单位服务拼装基础单位及三档比例，明细存操作量和基础量
- **可复用** 保留现有基础量转换分支
- **开发差距** 增加可验证的多级关系、用途默认值及单据换算快照，处理精度和历史变更
- **回归要点** 1箱4提每提6瓶，改包装后旧单仍为24瓶
- **源码** [UnitService.java:133](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UnitService.java#L133) · [DepotItemService.java:534](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L534) · [jsh_erp.sql:951](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L951)

### REQ-046 商品多条码管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L25)

- **已有依据** 扩展行关联条码、单位及SKU，新增会检查条码重复
- **可复用** 复用档案扫码入口及查重逻辑
- **开发差距** 区分主零售、别名和包装码，保证同租户并发唯一，保留前导零
- **回归要点** 扫箱码与辅助瓶码得到25瓶，打印均取主码
- **源码** [MaterialExtendService.java:135](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L135) · [MaterialExtendService.java:144](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L144)

### REQ-047 自动编码及企业自制条码

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L33)

- **已有依据** 单据编号已有序列取号，商品条码另行管理
- **可复用** 复用单据序列与商品条码校验
- **开发差距** 抽取对象级规则、重置周期及手工号冲突处理，新增企业Code128生成与回扫
- **回归要点** 跨日并发取号不重复，自制码可查回规格单位
- **源码** [SequenceService.java:79](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SequenceService.java#L79) · [SequenceService.java:114](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SequenceService.java#L114) · [MaterialExtendService.java:135](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L135)

### REQ-048 商品批次管理

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L41)

- **已有依据** 支持批号及有效期，但组拆、调拨和盘点路径拒绝批号类商品
- **可复用** 复用批次余额查询和明细字段
- **开发差距** 按仓库和批次贯通盘点、调拨、退货及自动中转，区分批号与序列号限制
- **回归要点** 两批各50，仅第二批调12，目的端批号及日期可追溯
- **源码** [MaterialModal.vue:151](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L151) · [DepotItemService.java:437](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L437) · [DepotItemService.java:494](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L494)

### REQ-049 商品效期及临期预警

**全新开发** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L49)

- **已有依据** 档案有保质期天数，明细存到期日，未见多级预警和锁定流程
- **可复用** 读取现有效期、批次及消息记录
- **开发差距** 增加最低剩余效期校验、分级预警、过期禁出与授权退损例外
- **回归要点** 剩6天触发7天阈值，已过期不可正常出库
- **源码** [MaterialModal.vue:102](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L102) · [DepotItemService.java:516](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L516) · [MsgService.java:104](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MsgService.java#L104)

### REQ-050 近效期优先出库

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L57)

- **已有依据** 批次查询按到期日升序，前端在批号处理分支取首行回填数量
- **可复用** 复用有余量批次查询与排序
- **开发差距** 服务端排除过期、冻结量并跨批拆行，外部消耗同用，保留逆向分配明细
- **回归要点** 20、50、100三批出60时扣20和40，缺货不部分扣
- **源码** [DepotItemMapperEx.xml:1062](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/resources/mapper_xml/DepotItemMapperEx.xml#L1062) · [BillModalMixin.js:604](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L604) · [DepotItemService.java:1399](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1399)

### REQ-051 库存上下限及库存预警

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L65)

- **已有依据** 档案可批设安全量，报表按仓库展示最低、最高及建议量
- **可复用** 预警表格及导出
- **开发差距** 按门店SKU汇总可用量，分离最低、安全、目标、最高，跟踪待办及申请
- **回归要点** 相同余量不同门槛仅在符合条件门店报警
- **源码** [MaterialModal.vue:258](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L258) · [StockWarningReport.vue:169](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L169)

### REQ-052 智能补货建议

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L73)

- **已有依据** 预警表已有建议入出库量，尚无完整供应周期计算及跨店寻源
- **可复用** 预警列表、请购入口
- **开发差距** 引入有效消耗、交期、安全量、在途与未发余量去重，按店内、跨店、采购顺序分配
- **回归要点** 目标350扣60、30、20后缺240，建议10箱，未确认不制单
- **源码** [StockWarningReport.vue:171](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L171) · [StockWarningReport.vue:244](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L244)

### REQ-053 商品拆包及转换

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L81)

- **已有依据** 拆卸单区分组合件与子件，普通包装另走单位换算
- **可复用** 拆卸明细及基础量转换
- **开发差距** 补不同SKU转换关系、损耗和费用分摊、来源批次与审批原子记账
- **回归要点** 25公斤转5袋各5公斤总成本守恒，单纯拆箱不制单
- **源码** [DisassembleModal.vue:280](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/DisassembleModal.vue#L280) · [DepotItemService.java:418](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L418) · [DepotItemService.java:536](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L536)

### REQ-054 商品组合及拆分

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L89)

- **已有依据** 已有组装、拆卸及子件类型检查，批号商品受限
- **可复用** 沿用双向单据和明细角色
- **开发差距** 补包装费用、不可回收损耗、拆分成本策略和批次双向追溯
- **回归要点** 投入100元组一盒，拆回各项与损耗合计100元
- **源码** [AssembleModal.vue:281](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AssembleModal.vue#L281) · [DisassembleModal.vue:280](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/DisassembleModal.vue#L280) · [DepotItemService.java:439](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L439)

### REQ-055 统一报表中心

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L97)

- **已有依据** 进销存支持导出，存在时段仓库明细和成本价流水
- **可复用** 复用报表页、导出和明细弹窗
- **开发差距** 统一组织与时点过滤、字段授权、抵销中转，新增库龄、在途、应付票款及外部核对报表
- **回归要点** 调拨100件总仓进出各100，企业采购量不增，穿透与导出一致
- **源码** [InOutStockReport.vue:30](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/InOutStockReport.vue#L30) · [MaterialDepotStockListWithTime.vue:106](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/MaterialDepotStockListWithTime.vue#L106) · [StockPriceInOutList.vue:43](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/StockPriceInOutList.vue#L43)

### REQ-056 总部及岗位管理驾驶舱

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part3.md#L105)

- **已有依据** 首页含今日销售、零售和采购卡片
- **可复用** 沿用图表卡片及首页容器
- **开发差距** 按岗位换指标和授权查询，移除不适用的销售金额，补门店切换、更新时间与穿透
- **回归要点** 切店后总额与同条件报表一致，无权限不返回成本
- **源码** [Analysis.vue:8](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/Analysis.vue#L8) · [IndexChart.vue:5](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L5) · [IndexChart.vue:21](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L21)

## 057–065 配方与赠品

### REQ-057 咖啡标准配方管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L1)

- **已有依据** 已有组装交易中的组合件与子件，未见总部标准配方主数据
- **可复用** 复用商品选择及单位换算。先核验produce插件能力
- **开发差距** 建设饮品标准产出和原料耗材清单，禁止自引用、门店自改和无效用量
- **回归要点** 两杯36克豆，三杯54克，两店一致
- **源码** [AssembleModal.vue:281](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AssembleModal.vue#L281) · [UnitService.java:133](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UnitService.java#L133) · [SystemConfigList.vue:350](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L350)

### REQ-058 原材料计量单位及精度管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L9)

- **已有依据** 操作量及基础量6位，换算率3位，实时单价6位，均价计算有4位舍入
- **可复用** 沿用十进制字段及基础量换算
- **开发差距** 统一数据库、计算、接口及输入精度，迁移前后核对余额，避免逐杯过早取整
- **回归要点** 1万克800元用1800克余656元，多次小额扣料累积一致
- **源码** [jsh_erp.sql:189](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L189) · [jsh_erp.sql:951](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L951) · [jsh_erp.sql:459](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L459) · [DepotItemService.java:1240](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1240)

### REQ-059 商品业务类型管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L17)

- **已有依据** 商品主档和单据行已有属性与组拆角色，不能表达现制商品直接耗料
- **可复用** 复用商品主档、扩展和选择组件
- **开发差距** 新增业务类型与库存策略，在外部映射时区分普通、组合、现制及耗材
- **回归要点** 一瓶水加一杯拿铁，仅扣水与配方原料，不扣成品咖啡
- **源码** [jsh_erp.sql:355](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/docs/jsh_erp.sql#L355) · [AssembleModal.vue:283](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AssembleModal.vue#L283)

### REQ-060 配方维护、审批及版本管理

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L25)

- **已有依据** 商品录入与组装单没有可按制作时点命中的配方版本
- **可复用** 商品选择、数量行编辑。先核验produce插件能力
- **开发差距** 新建配方复制、导入导出、审批发布、停用、试算、版本互斥与历史快照
- **回归要点** 10时换版后补传9时制作记录仍用旧版
- **源码** [MaterialService.java:161](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L161) · [AssembleModal.vue:173](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AssembleModal.vue#L173) · [SystemConfigList.vue:350](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/system/SystemConfigList.vue#L350)

### REQ-061 多规格、加料及原料替换

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L33)

- **已有依据** 多属性可表达规格，未见冷热、加料与原料替换规则引擎
- **可复用** SKU选项及基础单位
- **开发差距** 按杯型匹配版本后执行替换、加减、包装，映射缺失和互斥转异常
- **回归要点** 大杯22克加浓缩18克合40克，换奶后不扣原奶
- **源码** [MaterialModal.vue:162](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/material/modules/MaterialModal.vue#L162) · [MaterialExtendService.java:146](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialExtendService.java#L146)

### REQ-062 配方自动消耗出库

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L41)

- **已有依据** 其它出库可录数量，已有库存检查，未见制作事件展开及状态处理
- **可复用** 在改造后的出库服务上复用批次校验
- **开发差距** 按制作实例跨渠道防重，整杯原料原子扣减，区分未制取消、已制退款及迟到顺序
- **回归要点** 缺杯盖不扣豆，补齐重试只扣一次，已制退款不回库。取消先到不补扣，同杯销售与制作只耗一次
- **源码** [OtherOutModal.vue:213](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/OtherOutModal.vue#L213) · [DepotItemService.java:657](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L657) · [RetailBackModal.vue:255](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/RetailBackModal.vue#L255)

### REQ-063 原材料损耗及差异分析

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L49)

- **已有依据** 其它出库可录备注，非销售制作与单独材料领用尚未区分
- **可复用** 其它出库表格和审批记录
- **开发差距** 增加调机、试饮、培训等原因、制作事件关联和重复领用拦截，损坏走报损
- **回归要点** 调机20克只计额外领用，重做不重复扣
- **源码** [OtherOutModal.vue:102](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/OtherOutModal.vue#L102) · [OtherOutModal.vue:218](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/OtherOutModal.vue#L218)

### REQ-064 采购赠品入库及成本分摊

**全新开发** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L57)

- **已有依据** 采购允许填零金额，但成本回放在数量及金额都非零时才进入计算
- **可复用** 采购明细金额与成本回放框架
- **开发差距** 新增赠品关系、参考价值及尾差分摊，重构零额行入库数量与成本计量，分离应付
- **回归要点** 买100赠10入110件，应付仅100件，异品分摊总额守恒
- **源码** [PurchaseInModal.vue:335](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L335) · [DepotItemService.java:1226](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1226)

### REQ-065 采购赠品操作及业务联动

**需改造** · 批次 03 采购与调拨 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L65)

- **已有依据** 采购行已有原数量、已入库量与本次数量，未分开跟踪承诺赠品
- **可复用** 沿用订单关联及验收进度
- **开发差距** 拆分正常与赠送履约量，传给标签、中转、退货并记录协议调整理由
- **回归要点** 正常品收齐但欠赠10箱仍可查，全收后默认2640张
- **源码** [PurchaseInModal.vue:297](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L297) · [DepotItemService.java:555](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L555)

## 066–075 材料利用效率

### REQ-066 配方效益分析中心

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L73)

- **已有依据** 已有首页图表及成本流水，未见配方分析入口或多源数据模型
- **可复用** 图表卡片、明细查询
- **开发差距** 建设营业日、门店、材料和期间完整性视图，连接制作、理论与实盘，排除销售额
- **回归要点** 缺实盘标记不完整，不展示满分利用率
- **源码** [IndexChart.vue:21](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L21) · [StockPriceInOutList.vue:124](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/StockPriceInOutList.vue#L124)

### REQ-067 有效销售及实际制作数据管理

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L81)

- **已有依据** 原零售出退库行只有数量等交易信息，不能推断是否制作
- **可复用** 可借用原单与数量引用模式，旧零售入口继续隐藏
- **开发差距** 建立销售行、制作实例及状态事件映射，分开统计取消、已制退款、试饮和重做
- **回归要点** 正常500、已制退款5、赠饮8、重做3、培训4得520杯制作和500有效销售
- **源码** [RetailOutModal.vue:263](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/RetailOutModal.vue#L263) · [RetailBackModal.vue:255](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/RetailBackModal.vue#L255)

### REQ-068 理论原材料消耗分析

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L89)

- **已有依据** 已有商品基础量和组合件表达，未见逐制作事件标准耗料快照
- **可复用** 基础单位换算、商品字典
- **开发差距** 冻结选项及配方版本，按事件汇总基础量与适用包装，缺版本标记缺数
- **回归要点** 450杯18克加50杯20克共9100克，另加浓缩再增18克
- **源码** [DepotItemService.java:534](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L534) · [AssembleModal.vue:281](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AssembleModal.vue#L281)

### REQ-069 实际原材料消耗分析

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L97)

- **已有依据** 时段库存明细及复盘数量变化属于账面流水
- **可复用** 库存时段查询、仓库流水
- **开发差距** 按原料独立实盘边界反推实际耗量，剔除内部移库、盘差调整及自动耗料，避免循环验证
- **回归要点** 期初20000加10000加2000减3000减19500得9500，盘差入账后不变
- **源码** [MaterialDepotStockListWithTime.vue:106](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/MaterialDepotStockListWithTime.vue#L106) · [DepotItemService.java:1042](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1042)

### REQ-070 原材料损耗及配方执行效率

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L105)

- **已有依据** 现有安全库存和成本流水无理论与实盘配对计算
- **可复用** 成本及报表明细
- **开发差距** 新增差异率、利用率、额外耗用与未解释量，分母零标不可算，保留方向
- **回归要点** 9100对9500超400，已登记100后未解释300
- **源码** [StockWarningReport.vue:169](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L169) · [StockPriceInOutList.vue:124](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/StockPriceInOutList.vue#L124)

### REQ-071 原材料折算杯数分析

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L113)

- **已有依据** 库存已有基础量，缺适用制作杯数及材料范围
- **可复用** 数量换算及分组查询模式
- **开发差距** 按使用该材料的制作群体求加权单耗，分别反推豆、杯、盖折算量，显示估算限制
- **回归要点** 9500克除以18.2约522杯，无适用杯数时不推算
- **源码** [DepotItemService.java:536](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L536) · [StockPriceInOutList.vue:124](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/StockPriceInOutList.vue#L124)

### REQ-072 单杯材料成本分析

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L121)

- **已有依据** 已有移动成本及成本流水，暂无制作杯数和材料归因
- **可复用** 重构后门店SKU成本流水
- **开发差距** 按同期间可追溯价格分开原料、耗材及两种单杯成本，不能归属时只报综合值
- **回归要点** 500杯成本1515.50与1588.75，单杯差0.1465，不算毛利
- **源码** [DepotItemService.java:1213](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1213) · [StockPriceInOutList.vue:43](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/modules/StockPriceInOutList.vue#L43)

### REQ-073 配方效益分析驾驶舱

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L129)

- **已有依据** 现有首页展示销售及采购指标，缺材料效率数据集
- **可复用** 复用仪表卡片与趋势组件
- **开发差距** 增加门店对比、超耗构成、折算量、统一参考及实际成本两口径，排名剔除不完整样本
- **回归要点** 缺一期盘点不排名，补齐后可追查新结果
- **源码** [IndexChart.vue:5](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L5) · [Analysis.vue:8](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/Analysis.vue#L8)

### REQ-074 咖啡原材料日盘点

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L137)

- **已有依据** 服务存在复盘调整分支，批号盘点受限，未见原料周期盲盘任务
- **可复用** 单位换算、调整单据
- **开发差距** 新建营业日任务，按材料频率和实盘时点采集整包加余量、照片与复盘版本
- **回归要点** 19袋加500克为19500克，周盘不伪造每日实测
- **源码** [DepotItemService.java:449](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L449) · [DepotItemService.java:1138](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1138) · [UnitService.java:133](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UnitService.java#L133)

### REQ-075 配方损耗预警及异常追踪

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part4.md#L145)

- **已有依据** 已有站内消息写入及库存阈值查询，缺配方异常跟踪
- **可复用** 复用消息记录和筛选视图
- **开发差距** 按店及原料设双向阈值，数据完整后派单、举证、复核和关闭，关联差异审批
- **回归要点** 阈值5%时6%触发一次，明显低耗也预警，关闭不直接调库
- **源码** [MsgService.java:104](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MsgService.java#L104) · [StockWarningReport.vue:169](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/StockWarningReport.vue#L169)

## 076–100 启账、终端、协同及运维

### REQ-076 系统初始化向导

**全新开发** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L1)

- **已有依据** 租户创建能注册管理账号，商品和库存分别维护
- **可复用** 租户注册与商品期初录入
- **开发差距** 增加企业及门店独立启账向导、步骤负责人、缺项导航、进度暂存与恢复
- **回归要点** B店缺收货仓不能启账且不阻断A店业务
- **源码** [TenantService.java:100](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/TenantService.java#L100) · [MaterialService.java:174](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L174)

### REQ-077 数据导入中心

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L9)

- **已有依据** 已有下载模板和提交文件弹窗，商品及供应商分接口导入
- **可复用** 上传组件与商品条码校验
- **开发差距** 统一模板目录、行级错误导出、更新授权和后台批次进度，按业务主单原子导入并防重
- **回归要点** 100行资料2条错误可导98条，单据错一行整单拒绝
- **源码** [ImportFileModal.vue:30](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/ImportFileModal.vue#L30) · [MaterialController.java:493](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MaterialController.java#L493) · [MaterialService.java:973](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L973)

### REQ-078 期初库存及成本初始化

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L17)

- **已有依据** 商品明细维护仓库期初数量，仓库接口返回初始库存
- **可复用** 仓库期初记录及商品Excel解析
- **开发差距** 增加门店SKU汇总金额与均价、基础单位折算、批次效期及零成本授权校验，留存原值
- **回归要点** 同店100件1000元和200件2600元合并均价12元，其他门店不变
- **源码** [MaterialService.java:174](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MaterialService.java#L174) · [DepotController.java:257](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/DepotController.java#L257)

### REQ-079 期初财务往来初始化

**需改造** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L25)

- **已有依据** 供应商导入支持期初应付，并能查询期初往来
- **可复用** 供应商期初数与往来查询
- **开发差距** 补齐原单未结明细、预付退款及未收票、资金余额、总部逐店镜像校验，余额与明细防重
- **回归要点** 总部600与400对两店各500，即使总额平衡也要拦截
- **源码** [SupplierService.java:626](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L626) · [SupplierController.java:378](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SupplierController.java#L378)

### REQ-080 期初未完成业务及正式启账

**全新开发** · 批次 02 库存与期初 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L33)

- **已有依据** 采购订单可关联请购，普通单据可审核，未见迁移启账状态机
- **可复用** 单据来源选择和审核入口
- **开发差距** 建立历史来源、剩余执行量及期初已入账范围，业务财务双审锁账和差异更正
- **回归要点** 历史已发100已收60，启账后只收40且不重复扣源仓
- **源码** [PurchaseOrderModal.vue:58](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseOrderModal.vue#L58) · [DepotHeadController.java:179](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/DepotHeadController.java#L179)

### REQ-081 可视化打印模板设计中心

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L41)

- **已有依据** 三联打印按平台配置地址打开嵌入页，仓内未见模板编辑器
- **可复用** 现有打印弹窗宿主
- **开发差距** 增加纸张、拖拽组件、字段绑定、分页补行、测试打印与模板草稿发布版本
- **回归要点** 多页表头重复、合计仅一次，标签越界提示且草稿不影响生产版
- **源码** [BillModalMixin.js:1207](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1207) · [BillPrintProIframe.vue:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/dialog/BillPrintProIframe.vue#L18)

### REQ-082 业务单据打印模板

**需改造** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L49)

- **已有依据** 采购订单提供新旧三联打印入口，按审核开关控制按钮
- **可复用** 现有单据打印触发及单号定位
- **开发差距** 预置采购调拨库存财务配方模板，统一字段鉴权、盲盘遮蔽、状态水印和扫码查原单
- **回归要点** 无成本权限预览和导出均不可见金额，跨店扫码拒绝越权
- **源码** [PurchaseOrderModal.vue:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseOrderModal.vue#L18) · [BillModalMixin.js:196](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L196)

### REQ-083 工作站及打印设备配置

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L57)

- **已有依据** 打印依赖配置URL及iframe展示，无工作站设备注册链路
- **可复用** 标准网页打印入口
- **开发差距** 按工作站与单据类型绑定设备和纸张，接入本地队列、PDA设备适配及测试打印
- **回归要点** 两台设备独立保存默认机，离线不静默切换且不回滚库存
- **源码** [BillModalMixin.js:1222](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1222) · [BillPrintIframe.vue:20](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/dialog/BillPrintIframe.vue#L20)

### REQ-084 打印任务及历史记录

**全新开发** · 批次 04 票款、商品与耗料 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L65)

- **已有依据** 现有打印处理按单号拼接地址，弹窗接收展示参数
- **可复用** 单据号及预览入口
- **开发差距** 新建打印任务、商品价格及版本快照、设备回执和补打关联，分离换标确认
- **回归要点** 断联显示未知，补打10张保留原100张记录且不自动确认换标
- **源码** [BillModalMixin.js:1209](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1209) · [BillPrintProIframe.vue:55](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/dialog/BillPrintProIframe.vue#L55)

### REQ-085 统一工作台

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L73)

- **已有依据** 首页有今日采购及销售图卡，消息可按用户和状态计数
- **可复用** 图卡、消息计数及菜单权限
- **开发差距** 改为岗位工作台，切换门店刷新待办、异常和快捷入口，列表穿透并检验当前状态
- **回归要点** 待收货3笔穿透恰为3笔，跨店切换后不沿用旧数据
- **源码** [IndexChart.vue:21](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L21) · [MsgService.java:272](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/MsgService.java#L272)

### REQ-086 消息通知规则

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L81)

- **已有依据** 提供站内消息新增和列表查询，未见按业务事件匹配责任人的规则中心
- **可复用** 消息写入和读取接口
- **开发差距** 建立事件订阅、门店范围、责任人、业务链接、定时汇总及幂等触发
- **回归要点** 两店分单只见各自明细，价格生效后重试不重复发换标任务
- **源码** [MsgController.java:67](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MsgController.java#L67) · [MsgController.java:116](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MsgController.java#L116)

### REQ-087 消息渠道管理

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L89)

- **已有依据** 前端保留WebSocket构造代码，但初始化调用已注释。后端支持批量改状态及全部已读
- **可复用** 站内信查询、已读和消息组件
- **开发差距** 区分待办状态与消息状态，扩展渠道适配、授权、免打扰、去重、脱敏与失败重试日志。首期站内信和待办，企业消息及邮件仅留适配接口
- **回归要点** 浏览器拒绝通知仍可查站内信，全部已读不完成审批
- **源码** [HeaderNotice.vue:159](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/HeaderNotice.vue#L159) · [MsgController.java:222](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MsgController.java#L222) · [HeaderNotice.vue:82](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/HeaderNotice.vue#L82)

### REQ-088 超时提醒及逐级升级

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L97)

- **已有依据** 已启用Spring调度，站内消息可写入，未见逐级升级规则
- **可复用** 调度入口与消息写入
- **开发差距** 定义按业务及运输条件的计时起点、责任链、阶段去重、关闭与追踪
- **回归要点** 无区域时按配置跳级，收货后不再提醒，同阶段只派发一次
- **源码** [ErpApplication.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/ErpApplication.java#L18) · [MsgController.java:67](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/MsgController.java#L67)

### REQ-089 移动端工作台

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L105)

- **已有依据** 菜单有移动设备适配分支，首页以桌面统计为主
- **可复用** 设备判断和现有登录菜单
- **开发差距** 新增手机及安卓PDA竖屏工作台、扫码入口、门店切换与草稿上下文隔离
- **回归要点** 手机与PDA均可竖屏打开收货明细，切换门店不能误提草稿
- **源码** [UserMenu.vue:112](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/tools/UserMenu.vue#L112) · [IndexChart.vue:21](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/dashboard/IndexChart.vue#L21)

### REQ-090 PDA扫码采购验收

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L113)

- **已有依据** 采购入库表单已有条码回车录入及共享扫码处理
- **可复用** 采购扫码输入与订单关联界面
- **开发差距** 适配镜头与PDA连续采集、包装批次识别、撤销、打印张数、超收审批和自动中转
- **回归要点** 两箱各24再扫1瓶撤销后默认48张，超量未批不入账
- **源码** [PurchaseInModal.vue:85](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/PurchaseInModal.vue#L85) · [BillModalMixin.js:1021](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1021)

### REQ-091 移动端库存管理

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L121)

- **已有依据** PC调拨已支持扫码，进销存可查商品库存分布
- **可复用** 扫码调拨和库存查询
- **开发差距** 构建移动拣货、分批收货及拍照差异、动态盘点、报损、补打与换标，联通权限和在途
- **回归要点** 发10收8，PC可见8件入库和2件待处理，未批报损不扣库存
- **源码** [AllocationOutModal.vue:60](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/modules/AllocationOutModal.vue#L60) · [InOutStockReport.vue:333](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/report/InOutStockReport.vue#L333)

### REQ-092 移动端咖啡原材料日盘点

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L129)

- **已有依据** 已有库存及盘点汇总逻辑，未见咖啡日盘任务和营业日界面
- **可复用** 现有盘点库存基础和附件组件
- **开发差距** 新增跨日切换、按实际时点盲盘、包装余量换算、逐项保存、复盘与审批调整
- **回归要点** 凌晨3点切日时1点归前日，19袋千克装加500克为19500克
- **源码** [DepotItemService.java:1103](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1103) · [JUpload.vue:13](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/jeecg/JUpload.vue#L13)

### REQ-093 移动审批及管理查询

**需改造** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L137)

- **已有依据** 库存和资金单据均有审核反审核接口，菜单按审核配置过滤
- **可复用** 单据状态操作及菜单权限
- **开发差距** 补移动工作流详情、附件、金额分级、回避代理、并发节点校验及按范围查询
- **回归要点** PC已批后手机不可重复提交，付款审批不改变应付及银行余额
- **源码** [DepotHeadController.java:179](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/DepotHeadController.java#L179) · [AccountHeadController.java:100](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/AccountHeadController.java#L100) · [FunctionController.java:167](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/FunctionController.java#L167)

### REQ-094 弱网及离线操作

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L145)

- **已有依据** 现有请求设置超时，扫码依托在线单据页，未见离线队列
- **可复用** 请求封装与扫码表单
- **开发差距** 新增隔离且限时的离线采集草稿、照片队列、联网重校验、冲突处理和幂等重传
- **回归要点** 断网期间PC已收货，恢复后提示冲突不重复入账，换用户不可见原草稿
- **源码** [request.js:19](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/utils/request.js#L19) · [BillModalMixin.js:1021](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/views/bill/mixins/BillModalMixin.js#L1021)

### REQ-095 数据备份及恢复管理

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L153)

- **已有依据** 现有系统含数据库与本地或OSS附件存储，未见统一备份恢复中心
- **可复用** 调度框架及现有存储路径配置
- **开发差距** 新增云端备份、企业本地副本、日志归档、校验告警、恢复授权、当前副本和演练记录
- **回归要点** 损坏副本禁止恢复，隔离恢复核验账单和附件，记录耗时及数据缺口
- **源码** [ErpApplication.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/ErpApplication.java#L18) · [SystemConfigController.java:197](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L197)

### REQ-096 登录及账号安全管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L161)

- **已有依据** 已有登录接口、令牌及Redis会话数据，启动日志含默认账号提示
- **可复用** 会话映射及用户登录流程
- **开发差距** 强制改初密、清理默认凭据提示、弱密码检查、限速、设备撤销、MFA及权限即时刷新
- **回归要点** 禁用用户后手机与PC会话失效，转岗后原接口拒绝旧权限
- **源码** [UserController.java:135](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/UserController.java#L135) · [UserService.java:375](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/UserService.java#L375) · [ErpApplication.java:26](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/ErpApplication.java#L26)

### REQ-097 附件及文件管理

**需改造** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L169)

- **已有依据** 通用上传组件调用配置接口，支持本地和阿里OSS两类存储
- **可复用** 上传组件和双存储实现
- **开发差距** 统一附件绑定、类型大小内容校验、原件与预览分离、授权下载、访问审计及恢复
- **回归要点** 跨店复制链接不能下载，图片预览保留原件，恢复后关联可用
- **源码** [JUpload.vue:67](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-web/src/components/jeecg/JUpload.vue#L67) · [SystemConfigController.java:198](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L198) · [SystemConfigController.java:200](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/SystemConfigController.java#L200)

### REQ-098 外部系统接口管理

**全新开发** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L177)

- **已有依据** 已有插件管理及登录会话，未见独立外部系统授权和同步对账中心
- **可复用** 现有日志列表及插件信息接口可作为管理界面参考
- **开发差距** 建立系统凭据轮换、版本范围、映射、事件防重、回执重试、脱敏监控和逐日对账
- **回归要点** POS无权调凭证，API与Excel同源只扣一次，回执丢失先核实
- **源码** [PluginController.java:52](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/PluginController.java#L52) · [LogController.java:54](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/LogController.java#L54) · [PluginConfiguration.java:63](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/config/PluginConfiguration.java#L63)

### REQ-099 定时任务及运行监控

**全新开发** · 批次 01 基础模型 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L185)

- **已有依据** 入口已启用Spring调度，现有日志按列表查询，未见任务运行控制台
- **可复用** 调度框架和日志查询模式
- **开发差距** 建设任务注册、按业务时间运行、并发互斥、结果历史、失败通知和授权手工重试
- **回归要点** 调价定时及手工并发只产生一份换标任务，缺数据不参与配方排名
- **源码** [ErpApplication.java:18](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/ErpApplication.java#L18) · [LogController.java:54](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/controller/LogController.java#L54)

### REQ-100 数据一致性检查中心

**全新开发** · 批次 05 分析与交付 · [PRD原文](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/product/part5.md#L193)

- **已有依据** 现有库存计算组合期初、盘点与业务净量，供应商往来已有查询
- **可复用** 库存余额及供应商历史金额计算
- **开发差距** 建立每日勾稽任务、门店及单据下钻、异常派单、审批更正与复核，覆盖成本、往来、发票、接口、配方和换标
- **回归要点** 发100收95在途3已处置1，报告缺口1，重查不改账
- **源码** [DepotItemService.java:1103](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/DepotItemService.java#L1103) · [SupplierService.java:129](https://github.com/MuYuanShao/MJERP/blob/8036b128854b78168a9cc91cd959fd34f6bfce91/MJERP-boot/src/main/java/com/jsh/erp/service/SupplierService.java#L129)

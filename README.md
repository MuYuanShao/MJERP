# 项目总述

* 迈嘉ERP是一款面向中小企业的ERP 系统
* 目前包含进销存 + 财务 + 生产三个模块

# 开发初衷

* 迈嘉ERP降低企业的信息化成本
* 初学 JAVA 的同学可以下载源代码来进行学习交流

# 技术框架

* 核心框架：SpringBoot 2.0.0
* 持久层框架：Mybatis 1.3.2
* 日志管理：SLF4J 1.7
* 前端框架：Vue 2.7.16
* UI框架: Ant-Design-Vue 1.5.2
* 模板框架: Jeecg-Boot 2.2.0
* 项目管理框架: Maven 3.3.9

# 开发环境

建议开发者使用以下环境，可以避免版本带来的问题

* IDE: IntelliJ IDEA 2025.1.4.1
* DB: Mysql 8.0.24
* JDK: JDK 1.8
* Node: Node 20.17.0
* Maven: Maven 3.3.9
* Redis: 6.2.1
* Nginx: 1.12.2

# 服务器环境

* 数据库：Mysql8.0.24
* JAVA平台：JRE1.8
* Redis库：redis6.2.1
* Nginx代理：nginx1.12.2
* 操作系统：Windows、Linux等

# 本地启动

* 前端页面：http://localhost:3001
* 后端接口：http://localhost:9999/MJERP-boot
* 一键启动：`pwsh -NoProfile -File .\start-all.ps1`，停止：`pwsh -NoProfile -File .\stop-all.ps1`
* 数据库：MySQL，库名 `jsh_erp`，初始化脚本为 `MJERP-boot/docs/jsh_erp.sql`
* Redis：需在本地运行，连接信息见 `config/application.yml`
* 默认账号：租户管理员 `jsh / 123456`，平台运维 `admin / 123456`

# 升级与迁移

* 存量数据库升级前先备份，按 `MJERP-boot/docs/migrations/README.md` 顺序执行 `001`–`009` 迁移脚本；`MJERP-boot/docs/jsh_erp.sql` 只用于全新安装。
* 迁移 008 新增租户级“门店直收采购”开关（系统管理 → 系统配置 → 门店直收采购，默认关闭）和门店 + SKU 成本表 `jsh_store_sku_cost`；开启后采购入库走总仓统一采购、门店直收、自动调拨，成本按门店（绑定仓库共享）+ SKU 核算。
* 迁移 009 新增门店价格与商品标签：(a) 表 `jsh_store_price`、`jsh_label_template`、`jsh_label_print`；(b) 菜单“商品管理 → 门店价格与标签”（`/material/store_price`），并授权给租户管理员角色。门店价格按“门店 + 商品 + SKU + 零售单位 + 生效时间”优先于总部零售价；标签支持采购入库/调拨出库预览、零售单位换算默认张数、模板与打印历史。
* 2026-12-25 门店直收采购端到端验收证据见 `docs/验收证据-门店直收采购E2E-20261225.md`（36/36 通过，U01 库存/金额/故障回滚重试部分与 U09 部分岗位场景；不代表 U01–U10 已全部验收）；门店价格与标签基础能力证据见 `docs/验收证据-门店价格与标签E2E-20261225.md`（API 67/67、UI 14/14）。

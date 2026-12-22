# 项目总述

* 迈嘉ERP（原名：华夏ERP，英文名：jshERP）是一款面向中小企业的国产 ERP 系统
* 目前包含进销存 + 财务 + 生产三个模块

# 开发初衷

* 迈嘉ERP立志为中小企业提供开源好用的 ERP 软件，降低企业的信息化成本
* 个人开发者也可以使用迈嘉ERP进行二次开发，加快完成开发任务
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
* 后端接口：http://localhost:9999/jshERP-boot
* 一键启动：`pwsh -NoProfile -File .\start-all.ps1`，停止：`pwsh -NoProfile -File .\stop-all.ps1`
* 数据库：MySQL，库名 `jsh_erp`，初始化脚本为 `jshERP-boot/docs/jsh_erp.sql`
* Redis：需在本地运行，连接信息见 `config/application.yml`
* 默认账号：租户管理员 `jsh / 123456`，平台运维 `admin / 123456`

# 开源说明

* 本系统100%开源，遵守 Apache-2.0 协议，企业可以商用
* 支持全球73种语言，在登录后右上角“界面设置”页面进行切换

# 系统美图

* 首页
![输入图片说明](jshERP-web/public/static/screenshot/1.jpg)
* 零售管理
![输入图片说明](jshERP-web/public/static/screenshot/2.jpg)
* 采购管理
![输入图片说明](jshERP-web/public/static/screenshot/3.jpg)
* 销售管理
![输入图片说明](jshERP-web/public/static/screenshot/4.jpg)
* 仓库管理
![输入图片说明](jshERP-web/public/static/screenshot/5.jpg)
* 财务管理
![输入图片说明](jshERP-web/public/static/screenshot/6.jpg)
* 报表查询
![输入图片说明](jshERP-web/public/static/screenshot/7.jpg)
* 商品管理
![输入图片说明](jshERP-web/public/static/screenshot/8.jpg)
* 基本资料
![输入图片说明](jshERP-web/public/static/screenshot/9.jpg)
* 系统管理
![输入图片说明](jshERP-web/public/static/screenshot/10.jpg)

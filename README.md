# 高校宿舍综合管理系统
Dormitory Management System：JAVA EE 课程大作业公共基础工程。尚未开发业务模块、登录认证或权限控制，无默认登录账号密码。

## 技术栈与目录
后端 Java 17、Spring Boot 3.5.7、MyBatis-Plus 3.5.12、MySQL；前端 Vue 3、Vite、Element Plus、Axios、Vue Router。依赖版本固定在 pom.xml 和 package.json。
- backend：独立 Spring Boot 服务及公共响应、异常处理
- frontend：Vue 管理界面
- sql：数据库设计预留，无正式 SQL
- docs：架构、环境、规范与验证记录

## 启动
需要 JDK 17（或 JDK 21 编译为 release 17）、Maven 3.9.x、Node.js 22.12+ / 24、npm。工具缺失时请先配置，不自动安装。
在 backend 中运行 `mvn clean verify`，然后 `mvn spring-boot:run`。默认 dev 不创建数据源，端口 8080。
在 frontend 中运行 `npm install`（有锁文件后使用 `npm ci`），再执行 `npm run dev`。访问 http://127.0.0.1:5173。发布构建使用 `npm run build`。
开发代理将 /api 转发至 http://127.0.0.1:8080。生产部署需另配同源反向代理和 SPA 路由回退。

## 数据库配置
默认 dev 明确排除数据源自动配置，健康接口不访问数据库。目标 MySQL 8.4 LTS；当前只发现本机 8.0 安装目录，未验证连接。
数据库预定 dormitory_management，utf8mb4 / utf8mb4_0900_ai_ci，待审核后建库建表。
需要连接时，在启动进程环境或 IDE 中设置 SPRING_PROFILES_ACTIVE=prod、DB_URL、DB_USERNAME、DB_PASSWORD。不要提交真实凭据。.env.example 仅供参考，Spring Boot 不自动读取 .env。
prod 不适用于尚未准备数据库的首次启动；不要将 dev 和 prod 同时启用。

## 健康检查
GET http://127.0.0.1:8080/api/health
返回 {"code":200,"message":"服务运行正常","data":{"status":"UP"}}。此接口可公开访问，仅代表应用基础服务。

## 常见问题
- mvn 无法识别：先安装或定位 Maven 3.9.x；本阶段未自动安装或修改 PATH。
- 前端无法连接：检查 8080 服务、5173 代理及端口占用。
- 数据库报错：检查 profile、数据库是否存在、环境变量及连接权限；不得把健康接口成功当作数据库成功。
- Git：本地目录 D:/java实验/SMDS，分支 main，远程 https://github.com/3242857112-star/SMDS.git。尚无提交或推送，远程内容待认证后核实。
## 本机快速启动与验证
本机已找到 Maven 3.9.6：C:/Users/下点小雨/Documents/tools/apache-maven-3.9.6，无需重复安装。
PowerShell 进入 backend 后执行 `./start-dev.ps1`；它临时使用已有 JDK17/Maven，结束后恢复 JAVA_HOME，不修改系统环境。
本次 `mvn clean verify` 成功，2 个集成测试全部通过；后端实际启动并返回健康检查 HTTP 200，前端 Vite 代理同样返回 200。
验证时前端使用 http://127.0.0.1:5174（5173 已被先前开发进程占用）；默认启动端口仍为 5173，可用 `npm run dev -- --port 5174` 指定端口。
数据库未连接验证，登录与业务功能尚未实现。
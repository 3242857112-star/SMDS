# SMDS宿舍管理系统

JAVA EE课程项目，采用前后端分离架构。当前使用JDK17、Maven3.9.x、Spring Boot3.5.7、MyBatis-Plus3.5.12、MySQL8.0.45；前端为Vue3、Vite、Element Plus。

## 当前真实状态
- 前后端公共工程、健康接口与统一响应/异常基础已完成。
- 九张业务表已在本机正式数据库完成初始化；102字段、22外键等结构已核验，正式初始化484次检查通过。
- `sql/schema.sql`、`sql/data.sql`已在全新隔离库实际导入，最终188项检查通过。
- 登录认证、角色权限实现和五个业务模块尚未完成；登录页只是禁用提交的框架，没有公开默认登录账号或口令。
- 团队文件本轮仅整改，尚未提交或推送；Git分支状态以实际fetch结果为准。

## 目录
- `backend/`：Spring Boot公共工程及可移植启动脚本。
- `frontend/`：Vue页面框架、Axios与开发代理。
- `sql/`：审核冻结的正式九表DDL和虚构演示数据。
- `docs/team/`：可共享的团队脱敏文档，原始报告及会话证据保留本地。
- `tools/verification/`：可移植验证工具、隔离夹具、TSV和脱敏摘要；非应用启动依赖。

## 后端启动与测试
先将完整JDK17和Maven3.9.x配置到本机PATH，或在IDE/脚本参数中选择本机安装，不要求相同目录。
```powershell
cd backend
mvn verify
./start-dev.ps1
```
`start-dev.ps1`优先从PATH查找工具，支持`-JdkHome <JDK17目录>`、`-MavenHome <Maven目录>`和只检查工具的`-ValidateOnly`；仅临时为子进程选择JAVA_HOME，结束恢复，不改系统变量。Windows PowerShell5.1脚本以UTF-8 BOM保存。
默认`dev`明确关闭数据源，监听8080。`GET /api/health`只表示基础服务状态，不代表MySQL已连接。

## 数据库开发模式
通过IDE私有环境或启动进程设置`SPRING_PROFILES_ACTIVE=db`，并提供：
- `DB_HOST`：本机MySQL地址；
- `DB_PORT`：3306；
- `DB_NAME`：个人隔离开发数据库；
- `DB_USERNAME`：本机单独配置的开发账号，无团队默认账号；
- `DB_PASSWORD`：仅本机私有输入/环境，不写文件入库。

`backend/.env.example`只有名称和空占位；Spring Boot不会自动加载.env。设置环境后在backend执行`mvn spring-boot:run`，不要用固定dev脚本启动数据库模式。`prod`导入同一环境变量连接模板，不能同时启用`dev`与`db/prod`。
共享正式`dormitory_management`已经初始化，不用于日常写测试。数据库验证脚本默认没有库名或账号；正式库只读验证需额外显式参数。隔离验证工具禁止选择正式库。

## 正式SQL使用边界
`schema.sql`仅九表DDL，`data.sql`仅虚构演示数据，测试密码仅随机BCrypt哈希，没有可公开使用的默认口令。**应用启动不得自动执行正式SQL**，不得添加启动建表/导入配置。
两个文件只供获得独立授权后的首次空库初始化，不能重复导入现有正式库；不能删除、强制覆盖或修改审核SQL来重跑。生成许可不等于任意成员有正式执行权限。

## 前端启动
```powershell
cd frontend
npm ci
npm run dev
```
默认访问本机5173端口，Vite把`/api`代理至本机8080；后端需另行启动。生产构建`npm run build`，生产部署需独立配置同源代理和SPA回退。当前生产构建通过但有包体积警告。

## 团队开发与验证材料
- [团队文档索引](docs/team/README.md)
- [数据库环境说明（脱敏）](docs/team/02-数据库设计/数据库环境配置说明.md)
- [数据库设计与ER图](docs/team/02-数据库设计/数据库ER图.md)
- [正式SQL生成与隔离验证报告（脱敏）](docs/team/05-阶段验收/正式SQL生成与隔离验证报告.md)
- [正式数据库初始化报告（脱敏）](docs/team/05-阶段验收/正式数据库初始化报告.md)
- [后端环境检查（脱敏）](docs/team/06-开发规范/后端开发环境检查报告.md)
- [统一开发规范](docs/team/06-开发规范/团队统一开发规范.md)
- [五人模块边界](docs/team/06-开发规范/五人模块代码边界.md)
- [验证工具与危险操作门禁](tools/verification/README.md)
- [正式DDL](sql/schema.sql) / [演示数据](sql/data.sql)

公共接口/配置统一维护，五模块按独立目录开发；公共分页、Mapper、JSON处理和认证基础的待办以规范为准，不把规划当已实现功能。

### 数据库目标必须显式指定
团队成员必须使用自己的隔离测试数据库，不能把共享正式数据库作为日常开发或写测试目标。db模式的`DB_NAME`、`DB_USERNAME`、`DB_PASSWORD`均为必填；缺少`DB_NAME`时启动失败，不回退到`dormitory_management`。`DB_HOST`和`DB_PORT`可保留本机默认值。
`verify-database.ps1`要求显式提供`-DatabaseName`或本机进程环境`DB_NAME`，没有默认数据库；正式库只读检查还需额外的`-AllowFormalReadOnly`，此开关不提供任何数据库写权限。默认dev仍不启用数据源。

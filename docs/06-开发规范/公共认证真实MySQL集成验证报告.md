# 公共认证真实 MySQL 集成验证报告

## 进度与证据

批次2-A 真实 MySQL 认证、清理与最终离线回归全部通过。下文保留审批范围、准备阶段证据与最终验收记录。

已核对批次2报告、接入说明、身份与权限源码、批次1B审计记录、现有测试和 Git 状态。feature/foundation HEAD 为 9b25c201bb0d5d2e15d8af33b764909fe1fb754f，暂存区为空，保留已有未提交成果。未提交、推送或改动其他工作区。

|实际变更|内容|
|---|---|
|backend/pom.xml|显式 isolated-it + AUTH 选择 AuthenticationMySqlIT，默认和 A/B/C 选择保留|
|foundation/support 下 TestDatabaseGuard、IntegrationTargetPolicy、RealDatabaseAuthorization、GuardedIntegrationDataSource|扩展同一守卫及 Permit，独立授权标识、目标和账号，借用及物理建连重新校验|
|foundation/support 下 RealDatabaseInspector、ScopedSql、ScopedJdbc|复核目标、账号、TLS、准确授权及 SQL 白名单|
|AuthenticationMySqlIT、AuthenticationHarnessTest、AuthTargetPolicyTest|真实用例及无连接测试|
|tools/verification/auth-database|只读前检、初始化、授权、清理模板与验证入口|
|docs/06-开发规范|本报告和五模块接入说明更新|

现有生产认证代码保持原样。真实测试在显式 Servlet 测试上下文中引入既有 SecurityConfig、SessionConfig、AuthController、AuthenticationService 和实际 IdentityStore。唯一身份数据源是经 TestDatabaseGuard 创建的 GuardedIntegrationDataSource，夹具变更由另一个同样受守卫检查的数据源执行。未使用 Mock 身份替换真实用例中的 IdentityStore。

离线 A 阶段 BUILD SUCCESS，共 313 项通过，原 310 项及新增 3 项，0 失败、0 错误、0 跳过。新增测试验证许可边界、SQL 和授权白名单，以及真实用例使用的 Servlet 组装能在零数据库调用下提供 CSRF 入口、拦截匿名和缺少 CSRF 的请求。日志为 backend/target/foundation-database-validation/batch2a-regression-416c5630-2b24-4d1a-bd1f-04f8d11dd641.log。

生产 JAR 含 IdentityStore，未发现认证 IT、测试守卫、测试应用配置或测试专用资源。JAR SHA256 为 A17D3FFB7E57452B7AED8A8F8AB153B2CC28C3D340388B46B617C1DE772553F6。正式 SQL 工作文件 SHA256 如下。

- schema.sql：5EA836324B639618677BECD40E8E944E123FE3AF91CB065C6998F9245DEDC929
- data.sql：B56A7D841E00F0659F679FF335FF75844A839A0EC18F3A0D75DF046F89887635

## 一次性授权范围

唯一候选目标为 127.0.0.1:3306/smds_test_member5_auth_it，MySQL 8.0.45、TLS、utf8mb4、utf8mb4_0900_ai_ci。独立申请标识为 SMDS-FOUNDATION-AUTH-IT。前批 B/C 授权不能开启此目标。正式库不会作为探测对象。

|本机账号|唯一表|精确权限|
|---|---|---|
|smds_it_member5_auth@127.0.0.1|smds_test_member5_auth_it.sys_user|SELECT|
|smds_it_member5_auth_fixture@127.0.0.1|同表|SELECT(id)、UPDATE(role)、DELETE|
|操作者提供的安装管理员|服务器必要只读元数据及本次新增对象|前检、初始化、授予上述权限和清理。账号不注入认证测试|

夹具账号不读密码哈希，不进入认证应用的 Servlet 上下文。守卫只转发固定 SQL，允许该账号把 ID 103 的角色改为 ADMIN 和删除 ID 104。MySQL 的表级 DELETE 权限本身不能限制行，因此夹具账号仅用于本次临时测试并在清理时锁定。两账号强制 TLS、无默认角色、无库通配授权、无全局权限、无 GRANT OPTION。

授权请求涵盖以下一次执行顺序。

1. 用操作者本机隐藏输入的安装凭据连接固定本地实例，默认库留空。运行 00-preflight.sql，校验版本、TLS cipher、mandatory_roles 为空、目标库不存在、两个专用用户名在任意 host 均不存在。只查询 mysql.user 的用户名存在性计数，不读认证字段。任一检查失败停止。
2. 审核 tools/verification/auth-database 的 SQL 模板。由操作者在本机生成一个单次使用的合成登录口令，为四行分别用 BCrypt 随机加盐生成哈希。使用两份不同的测试数据库密码。批准后才在内存中替换模板参数，验证哈希与凭据格式，移除禁止直接执行的 SIGNAL。所有明文凭据只在受控本机输入，不写日志、Git 或持久 SQL。运行 01 创建一个库和一张最小 sys_user，并插入四行固定合成数据，再运行 02 创建、授权并解锁两个专用账号。
3. 使用 Invoke-AuthenticationValidation.ps1 本地隐藏输入两份数据库密码与一次性登录口令。真实测试覆盖实际读取、密码正确/错误、未知/禁用、角色变化、删除、CSRF、注销、两个会话独立以及关闭受控数据源后的统一 500。未经授权不运行该命令。真实结果以新 RunId 的测试报告为准。
4. 仅对已确认为本轮创建的对象运行 03 清理。先锁定新增账号，再按固定 ID 与用户名组合删除合成数据并确认计数为零。保留空表与锁定账号作为证据，不自动 DROP。DDL 中途失败停止，按已完成步骤锁定本次创建的账号，保留对象及记录，不自动重试。若已知部分对象创建但不能确认归属，停止并报告。角色或删除用例已修改夹具后不直接重跑，需要先明确恢复四行的初始状态。

模板与入口均在 tools/verification/auth-database 下。模板保持审核用占位符，准备阶段无数据库连接、无 SQL 执行。现有隔离 B/C 账号和探针库不参与认证验收。

## 团队接入

本批不新增生产 HTTP 路径、认证字段或角色。接入说明补充了业务权限过滤、事务内归属复核与真实验收边界。团队继续使用统一身份和范围服务。

## 授权执行准备记录

已收到本阶段一次性授权。执行前再次确认分支、HEAD、正式 SQL 哈希及四份 SQL 和验证脚本哈希均与准备阶段一致。新增 ExecuteAuthValidation.java 作为交互式执行器，复用并固定校验已审核 SQL 和验证脚本的 SHA256。该执行器在内存中生成四个独立盐的 BCrypt 哈希，完成前检后才执行初始化，随后调用已审核验证脚本，测试成功后按批准范围清理并复核锁定状态。执行器已使用缓存依赖编译成功。操作者在本机隐藏输入凭据后成功完成执行。
## 最终验收

2026-12-10，MySQL 8.0.45 通过 TLS 前检。目标及两个指定账号原先不存在。执行日志记录一个隔离库、一张最小 sys_user 和四条合成记录创建成功，两个账号授权完成。认证账号实测仅有该表 SELECT；夹具账号实测仅有 SELECT(id)、UPDATE(role)、DELETE。真实借用前复核账号与授权，清理阶段仅锁定账号，未调整这些权限。

AuthenticationMySqlIT 真实集成用例 1/1 通过。IdentityStore 从真实表按用户名和主键读取，并校验四条记录对应的登录、禁用、角色变化、删除场景。正确 BCrypt 密码登录成功，错误密码、未知用户和禁用用户返回统一 401。真实身份链下的 CSRF 缺失拒绝、正常退出及两个独立会话通过。角色变更和账号删除使旧 Session 失效。受控数据源关闭后，身份复核和新登录返回统一 500。AUTH 与 AUTH_FIXTURE 连接池均记录 Shutdown completed。

清理先锁定两个本次创建的账号，再按固定 ID 与用户名删除本轮数据。最终复核合成数据计数 0、锁定账号数 2，保留空测试表和锁定账号。前两次交互输入缺失或不符合格式，在连接前退出；真实测试成功后未重试、未恢复夹具。

- 初始化及清理证据：backend/target/foundation-database-validation/auth-provision-a20dfe74-847b-4598-a5e0-2fc1854bdf69/operator.log。
- 真实测试证据：backend/target/foundation-database-validation/auth-fed43c1e-ecd3-4d61-a744-3cb253ca6560/maven-auth.log 及该目录的 reports。
- 清理后重新执行离线回归，Surefire 131 项、Failsafe 182 项，共 313 项，0 失败、0 错误、0 跳过。BUILD SUCCESS。日志为 backend/target/foundation-database-validation/batch2a-regression-13556f2a-d283-47a3-a198-155d3b3443aa.log。
- 生产 JAR 再验通过。IdentityStore 在包内，认证测试、测试守卫和测试配置未入包。JAR SHA256 仍为 A17D3FFB7E57452B7AED8A8F8AB153B2CC28C3D340388B46B617C1DE772553F6。
- 两份正式 SQL 哈希与上文一致。feature/foundation HEAD 仍为 9b25c20，索引为空。未访问正式库，未提交或推送。

验收覆盖隔离 MySQL 和真实身份链。跨站、多实例部署及各业务模块的资源权限仍按团队接入边界验收。
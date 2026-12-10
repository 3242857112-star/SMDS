# SMDS 公共基础架构最终交付与五模块启动报告

2026-12-10（Asia/Shanghai）。公共开发基线通过离线交付审查。五名成员可以按各自目录和契约开始开发。本报告把开发启动与真实 MySQL 业务验收分开记录。

## 最终验收

|项目|结果|
|---|---|
|后端完整离线 verify|324/324，Surefire 142、Failsafe A 182，0 失败、0 错误、0 跳过|
|生产 JAR|包含 CurrentUser 和 ScopeFragments；没有 H2、测试 Profile、测试 Mapper、认证 IT、隔离测试代码或操作器|
|模板检查|修正楼栋 address 上限为 255，与正式 DDL 一致；房间停用路径 ID 改为 ApiIds.parse。修正后复制的五份 Java 模板均编译通过，五份 XML 文档均解析通过|
|模块目录|所有者与目录已明确。生产代码尚未创建空业务包或占用模块接口|
|Git|feature/foundation，9b25c201bb0d5d2e15d8af33b764909fe1fb754f，暂存区为空，现有未提交成果保留|
|访客 Worktree|仍为 feature/visitor、同一 HEAD。七份未跟踪文件的路径和 SHA256 在前后逐一比对一致，跟踪文件状态和暂存区无变化|

离线构建日志位于 backend/target/foundation-database-validation/release-verify-c439c496-a0bb-4d14-bf11-054d9e754dc3.log。模板编译证据位于同目录下 final-template-audit/javac.log。JAR SHA256 为 5E71D35CC2FECFB8BD43A053648339ABA421B004780BDF547543E583BCDE080A。

- schema.sql SHA256：5EA836324B639618677BECD40E8E944E123FE3AF91CB065C6998F9245DEDC929
- data.sql SHA256：B56A7D841E00F0659F679FF335FF75844A839A0EC18F3A0D75DF046F89887635

正式 SQL 与历史基线一致。审查未连接 MySQL，未降低旧断言或清理旧验证证据。

## 公共功能和模块启动条件

成员从 Controller 调用本模块 Service，以 Result 封装结果。由 CurrentUser 产生可信操作人，DataScopeService 和 ResourceAccessService 提供 SELF、MANAGED_BUILDINGS、ADMIN 范围。详情和写操作仍需复核资源事实，列表与 COUNT 共用同一 SQL 权限片段。使用 PageRequest、PageResult 和固定列排序。ID 用十进制字符串，数字总数和 version 保留数值。LocalDateTime 使用 Asia/Shanghai 的固定三位毫秒格式。公共异常处理负责安全输出，业务异常交给框架回滚和转换。

写入由应用 Service 发起 REQUIRED 事务，跨模块基础命令由 Owner Service 参与同一事务，按学生、楼栋、房间、住宿、访客或报修锁序复核范围和状态。公共配置、身份、安全、通用响应、分页、SQL 权限片段和正式 SQL 由公共维护者维护。各业务 Owner 负责自己的规则、Mapper、XML、日志和测试；团队成员不自行修改正式 SQL。

|成员|独占代码与数据|可以开始的工作与验收重点|
|---|---|---|
|1 楼栋|modules/building/**、mapper/building/**、building|楼栋范围、宿管资料摘要和楼栋/初始房间同事务。外向跨业务 FK 的课程口径仍待教师确认|
|2 房间|modules/room/**、mapper/room/**、room|主责楼栋、停用前的占用与在内访客检查、Owner 调用访客取消、容量控制|
|3 住宿|modules/accommodation/**、mapper/accommodation/**、accommodation 与 accommodation_log|学生与父资源锁顺序、有效入住和床位唯一、住宿历史和人数原子更新|
|4 报修|modules/repair/**、mapper/repair/**、repair 与 repair_log|本人或主责楼栋范围、状态和版本 CAS、日志回滚；日志跨表写入不等于跨业务主表写入|
|5 访客|modules/visitor/**、mapper/visitor/**、visitor 与 visitor_log|六接口不变。学生行锁内精确去重，按 MySQL 毫秒、排序规则和电话 NULL 比较；状态与日志同事务|

五个 Java 包均以 com.dormitory 为根，前端分别拥有 src/api/<module>.js 和 src/views/<module>。模块测试用同名包，不跨模块改对方 Entity 或 Mapper。访客六接口为 POST/GET /api/visitors、GET /api/visitors/{id} 和三个 POST 动作 check-in、check-out、cancel，无修改接口。

## 待实际 MySQL 验收

此前真实 MySQL 已验收隔离守卫、探针事务/并发及身份认证。批次 3+4 的新分页和事务用例运行在独立 H2 内存模式，不能替代 MySQL 8.0.45 上的端到端业务验收。待各 Owner 提交实际 Mapper 后，使用另行批准的隔离测试夹具验证 scoped JOIN 的 LIST/COUNT、InnoDB 锁顺序、住宿生成列碰撞、访客排序规则和电话 NULL 安全比较、每模块业务级回滚。不得使用正式库、已锁定的认证测试账号或扩大探针库权限。

## 一次性发布授权申请

建议从当前 feature/foundation 提交以下精确白名单，只推送同名远程分支 `origin/feature/foundation`，再创建以 `develop` 为目标的审核 PR。PR 合并及直接推送 develop/main 不在本申请范围内。发布前应只读核实远端同名分支、develop 基线及历史，并复查白名单内容和 SQL 哈希；如出现远端同名不同历史或审核范围偏差则停止。当前只核对了本地远端跟踪引用，未声称已查询本次 GitHub 实际 HEAD。不得强制更新任何分支。

白名单 82 个路径，包含 75 个代码、配置、测试和工具路径及 7 份文档。文档位于既有忽略目录，后续仅对此处列出的文档按明确路径处理。初始扫描未发现私钥头、常见 GitHub/云访问密钥格式或发布文档失效内部链接。排除 target、原始日志和证据、个人文件、真实 .env、正式 SQL、其他历史文档及访客工作区文件。

### 精确文件白名单

- `backend/.env.example`
- `backend/pom.xml`
- `backend/src/main/java/com/dormitory/exception/GlobalExceptionHandler.java`
- `backend/src/main/java/com/dormitory/common/ApiIds.java`
- `backend/src/main/java/com/dormitory/common/mapper/StringListJsonTypeHandler.java`
- `backend/src/main/java/com/dormitory/common/page/PageRequest.java`
- `backend/src/main/java/com/dormitory/common/page/PageResult.java`
- `backend/src/main/java/com/dormitory/common/time/BusinessTime.java`
- `backend/src/main/java/com/dormitory/common/transaction/WriteChecks.java`
- `backend/src/main/java/com/dormitory/config/BusinessTimeConfig.java`
- `backend/src/main/java/com/dormitory/config/MyBatisPaginationConfig.java`
- `backend/src/main/java/com/dormitory/exception/DatabaseConflict.java`
- `backend/src/main/java/com/dormitory/identity/Role.java`
- `backend/src/main/java/com/dormitory/identity/StudentLockService.java`
- `backend/src/main/java/com/dormitory/identity/UserStatus.java`
- `backend/src/main/java/com/dormitory/security/AuthController.java`
- `backend/src/main/java/com/dormitory/security/AuthenticationService.java`
- `backend/src/main/java/com/dormitory/security/CurrentUser.java`
- `backend/src/main/java/com/dormitory/security/CurrentUserSnapshot.java`
- `backend/src/main/java/com/dormitory/security/IdentityStore.java`
- `backend/src/main/java/com/dormitory/security/SecurityConfig.java`
- `backend/src/main/java/com/dormitory/security/SecurityResultHandlers.java`
- `backend/src/main/java/com/dormitory/security/SessionConfig.java`
- `backend/src/main/java/com/dormitory/security/SessionIdentityRevalidationFilter.java`
- `backend/src/main/java/com/dormitory/security/scope/DataScope.java`
- `backend/src/main/java/com/dormitory/security/scope/DataScopeService.java`
- `backend/src/main/java/com/dormitory/security/scope/ResourceAccessService.java`
- `backend/src/main/java/com/dormitory/security/scope/ScopeFilter.java`
- `backend/src/main/resources/mapper/common/ScopeFragments.xml`
- `backend/src/test/java/com/dormitory/config/BusinessSerializationTest.java`
- `backend/src/test/java/com/dormitory/foundation/GuardBootstrapLifecycleTest.java`
- `backend/src/test/java/com/dormitory/foundation/TestDatabaseGuardTest.java`
- `backend/src/test/java/com/dormitory/foundation/business/BusinessApiTest.java`
- `backend/src/test/java/com/dormitory/foundation/business/BusinessPersistenceTest.java`
- `backend/src/test/java/com/dormitory/foundation/it/IsolatedEnvironmentIT.java`
- `backend/src/test/java/com/dormitory/foundation/it/RealDatabaseIT.java`
- `backend/src/test/java/com/dormitory/foundation/it/RealPreparationIT.java`
- `backend/src/test/java/com/dormitory/foundation/support/AuthTargetPolicyTest.java`
- `backend/src/test/java/com/dormitory/foundation/support/CountingDataSource.java`
- `backend/src/test/java/com/dormitory/foundation/support/GuardedIntegrationDataSource.java`
- `backend/src/test/java/com/dormitory/foundation/support/GuardedIntegrationDataSourceConfiguration.java`
- `backend/src/test/java/com/dormitory/foundation/support/GuardedTestDataSourceConfiguration.java`
- `backend/src/test/java/com/dormitory/foundation/support/IntegrationTargetPolicy.java`
- `backend/src/test/java/com/dormitory/foundation/support/IsolatedDatabaseTest.java`
- `backend/src/test/java/com/dormitory/foundation/support/IsolatedIntegrationDatabaseTest.java`
- `backend/src/test/java/com/dormitory/foundation/support/IsolatedProvisioner.java`
- `backend/src/test/java/com/dormitory/foundation/support/IsolatedTestBootstrap.java`
- `backend/src/test/java/com/dormitory/foundation/support/IsolatedTestContextCustomizerFactory.java`
- `backend/src/test/java/com/dormitory/foundation/support/RealDatabaseAuthorization.java`
- `backend/src/test/java/com/dormitory/foundation/support/RealDatabaseInspector.java`
- `backend/src/test/java/com/dormitory/foundation/support/ScopedJdbc.java`
- `backend/src/test/java/com/dormitory/foundation/support/ScopedSql.java`
- `backend/src/test/java/com/dormitory/foundation/support/TestDatabaseEnvironmentPostProcessor.java`
- `backend/src/test/java/com/dormitory/foundation/support/TestDatabaseGuard.java`
- `backend/src/test/java/com/dormitory/security/AuthenticationHarnessTest.java`
- `backend/src/test/java/com/dormitory/security/AuthenticationMySqlIT.java`
- `backend/src/test/java/com/dormitory/security/DataScopeTest.java`
- `backend/src/test/java/com/dormitory/security/SecurityContractTest.java`
- `backend/src/test/java/com/dormitory/security/SessionRepositoryTest.java`
- `backend/src/test/resources/META-INF/spring.factories`
- `backend/src/test/resources/application-test-it.yml`
- `backend/src/test/resources/application-test.yml`
- `backend/src/test/resources/business-fixtures/ScopedRepairMapper.xml`
- `tools/verification/auth-database/00-preflight.sql`
- `tools/verification/auth-database/01-schema.sql.template`
- `tools/verification/auth-database/02-grants.sql.template`
- `tools/verification/auth-database/03-cleanup.sql.template`
- `tools/verification/auth-database/ExecuteAuthValidation.java`
- `tools/verification/auth-database/Invoke-AuthenticationValidation.ps1`
- `tools/verification/foundation-database/01-admin-accounts.sql.template`
- `tools/verification/foundation-database/02-fixture-schema.sql.template`
- `tools/verification/foundation-database/03-runtime-grants.sql.template`
- `tools/verification/foundation-database/04-lock-only-recovery.sql.template`
- `tools/verification/foundation-database/Invoke-IsolatedValidation.ps1`
- `tools/verification/foundation-database/Provision-IsolatedDatabase.ps1`
- `docs/06-开发规范/公共认证与权限体系接入说明.md`
- `docs/06-开发规范/公共认证真实MySQL集成验证报告.md`
- `docs/06-开发规范/SMDS统一API与数据传递规范.md`
- `docs/06-开发规范/SMDS跨模块调用与事务规范.md`
- `docs/06-开发规范/五模块统一开发模板与接入指南.md`
- `docs/06-开发规范/公共业务开发基础批次3+4完整实施报告.md`
- `docs/06-开发规范/SMDS公共基础架构最终交付与五模块启动报告.md`

发布后建议记录提交哈希和 PR 链接。五名成员从负责人审核并发布的 develop 基线各自分支开展工作；现有访客成果的整合由该成员在其自己的工作区处理。

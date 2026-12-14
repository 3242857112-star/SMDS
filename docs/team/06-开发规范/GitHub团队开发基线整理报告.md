> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/06-开发规范/GitHub团队开发基线整理报告.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# GitHub团队开发基线整理报告
日期：2026-12-03（Asia/Shanghai）。结论：已完成分支同步检查、全文件分类、秘密/机器路径审核与构建验证；尚未形成可直接提交的无风险develop基线，需先确认B类范围并处理下列文档/脚本问题。本次没有暂存、合并、变基、提交或推送。

## 1. 本地和远程Git状态
远程： https://github.com/3242857112-star/SMDS.git 。当前分支main。
已执行一次正常fetch（仅临时HTTP/1.1参数，无全局配置修改），随后ls-remote读取最新heads；没有merge/rebase。

|分支|本地提交|远程最新提交|本地独有/远程独有|结果|
|---|---|---|---|---|
|main|889a6b3333af9998ffb7226508ab0e9663436778|同左|0/0|一致|
|develop|889a6b3333af9998ffb7226508ab0e9663436778|同左|0/0|一致|
历史：af9ad60 Initial commit → 889a6b3 初始工程；远程没有新提交，未发现历史分叉。fetch未移动本地main/develop，只更新远程跟踪信息。
暂存区开始及结束均为空，git diff --cached无文件。原工作区有3个已跟踪修改：.gitignore、backend/.env.example、backend/src/main/resources/application-prod.yml；其余后续成果多数未跟踪。未跟踪不等于丢失，均保留本地。
当前main工作区承载后续成果，并非这些成果已经提交main；后续获审后应在develop整理提交，不把main直接作为团队日常开发分支。本阶段没有切分支或创建分支。

## 2. 分类原则与实际结果
A：应进入团队基线的功能/SQL/设计/规范/报告及必要图形；B：隔离工具、证据、启动脚本和环境样例需人工决定；C：真实凭据、个人路径/账户及敏感授权内容、实际.env、构建产物等不得直接提交。
A/B按文件用途分类，不代表整份内容已获准提交；含C类内容的A/B文件标“暂缓”，必须制作脱敏团队版本或完成获审修订后再纳入。不能因为文件属于报告就忽略里面的本机信息。
扫描覆盖Git已跟踪与非忽略未跟踪118文件；本报告新增后完整清单119文件，其中用途A83、B36。当前需处理的机器路径文件14个，账号/授权元数据文件4个，可能重叠；具体文件/行号见附录，不回显具体私人路径或凭据。
禁止内容的当前文件组：backend/target/、frontend/node_modules/、frontend/dist/、backend/database-check-result.local.json已忽略；.git/不是项目交付文件。不得提交真实.env、Token、私钥、连接口令。完整非忽略文件清单及分组见末尾，不列举成千上万依赖/构建产物。

## 3. 敏感信息与历史检查
检查项包括GitHub Token/AWS访问密钥特征、私钥头、环境密码字面量、YAML密码、凭据文件名、本机绝对路径及SHOW GRANTS/账户元数据。只记录文件及行号，不输出疑似秘密值。
结果：未发现真实数据库口令、Token或私钥字面量。backend/verify-database.ps1第7行初筛命中“password:”文字，人工复核为隐藏输入提示，不含密码，判为误报。脚本中PtrToStringBSTR用于临时传值不是硬编码秘密。模式扫描不是绝对不存在所有秘密的证明。
application-db.yml账号/密码只有环境占位引用；application-prod.yml仅导入db配置。backend/.env.example密码空，root为示例账号名而不是密码；仍列B由团队确认是否改为普通开发账号说明。
sql/data.sql的BCrypt为随机测试口令哈希，明文已丢弃，不是MySQL真实凭据，按用户允许的虚构演示数据纳入A；不能把测试哈希当真实默认登录口令。
逐次扫描现有两次Git提交：889a6b3中的README.md、backend/start-dev.ps1已经含机器路径；未发现同类真实秘密特征。旧机器路径存在历史，不能通过只修改当前文件谎称历史已清除；本阶段不改写历史，当前树的可移植性整改应通过未来正常新提交完成。
只读检查原始execution.md包含root账号/权限信息，不应直接进入公共团队基线。保留原始证据本地，建议另产脱敏副本供审核，再决定B类证据是否收录；不覆盖或删除原始记录。

## 4. 公共基线检查
|检查项|当前真实状态|提交前建议|
|---|---|---|
|JDK/Maven|pom java.version/release=17；已有Maven3.9.6和JDK17可用|README使用通用JDK17/Maven3.9.x要求，不写本机安装位置；不改系统JAVA_HOME|
|依赖|Boot3.5.7/MP3.5.12，Connector由BOM锁定；现有构建通过|不在本阶段新增登录、分页或业务依赖；后续公共配置单独审阅|
|dev|默认排除数据源，适合基础健康测试|说明dev不是数据库开发模式；启动脚本名称不可让同学误认为已连接DB|
|db|DB_HOST/PORT/NAME/USERNAME/PASSWORD，Hikari超时/连接池明确|正确使用启动进程环境或IDE私有设置，.env不会自动加载；个人测试不能共写正式演示库|
|prod|通过config.import加载db配置|不要同时启用dev与db/prod；生产凭据由部署环境提供|
|后端启动|在backend执行mvn verify、mvn spring-boot:run，默认dev/8080|连接开发库时明确db profile，凭据本地设置；MySQL8.0.45现有实例不要求升级|
|前端启动|frontend npm ci、npm run dev，默认5173，代理/api→8080|团队首次拉取锁文件后用npm ci；端口冲突显式指定，不改公共配置凑本机端口|
|README|仍写“无正式SQL、数据库未验证、未推送、目标8.4、DB_URL”，包含本机路径|必须在下一次获审修订中改为最新事实与DB_*，并采用相对目录和通用启动步骤；当前不应直接当团队启动指南|
|本地脚本|start-dev.ps1含机器专属JDK/Maven/仓库路径；其他脚本依赖工作区.tools|B：建议参数化、PATH/环境定位后再收录，不能让成员照抄本机路径；正式初始化器不得变成自动启动动作|
|.gitignore|已排除target/node_modules/dist/IDE/.env/log/本地结果|尚未覆盖application-local.properties、通用.local文件和常见私钥容器；建议显式补充私有配置/密钥路径，不能全局忽略.sql误伤正式SQL；变更需审核|
|三份规范|docs/06已有环境检查、团队规范、代码边界，内容完整|A但环境检查有本机路径，先生成脱敏团队版本或获审修订；并行启动依赖公共基础待办仍存在|

### README获审修订应包含的明确内容
保持项目简介与技术栈，标明当前九表SQL已生成、实际初始化报告存在、认证/五模块尚未开发；用backend/frontend/sql/docs相对路径。
启动步骤：配置JDK17与Maven3.9.x；backend执行mvn verify、默认dev启动；frontend执行npm ci、npm run dev。数据库模式使用SPRING_PROFILES_ACTIVE=db与五个DB_*变量，不写密码值。
注明正式SQL为首次空库初始化文件，执行需独立授权，禁止启动自动执行；测试使用个人隔离库。链接三份开发规范与数据库报告，不引用私人目录。
这是一份具体修订清单，不是声称README已经更新；本次只新增整理报告，以便审核分类与修订范围。

## 5. 提交前实际构建
|命令|实际结果|范围|
|---|---|---|
|backend：mvn -Dmaven.repo.local=<本机缓存> --no-transfer-progress verify|BUILD SUCCESS，2测试，0失败/0错误/0跳过；23:23:36完成|JDK17、默认dev，无数据库连接测试；不访问/修改正式库|
|frontend：npm run build|通过，1486模块，11.46秒|主JS约1015.63kB，gzip337.78kB，有>500kB警告，不是失败|
|git diff --check|无内容错误，仅既有LF/CRLF提示|不为消除提示重写全部文件|
暂存区保持为空，没有任何未批准B/C文件被自动加入。构建成功不意味着当前文件可直接全部git add。

## 6. 正式SQL冻结
schema.sql SHA256 F679050BA93D0CBC8F88D2F309C9CF760C6FDFB05A4540BF18405C9B0EF5570E；data.sql SHA256 E30483FFAAD811D8EBD6CCB38764C505188640A01CCFD7793CDAE454DA85E9E7，均与审核值一致。
没有修改数据库设计、SQL、正式数据库或历史证据；隔离测试/正式初始化报告引用先前真实结果，本次未重跑数据库初始化。

## 7. 建议提交计划（仅计划，未暂存/执行）
前提：用户批准B类范围、文档/脚本脱敏方式与README/.gitignore可移植性整改；明确个人原始证据保留本地。先制作明确allowlist，再暂存，禁止git add .或git add -A把全部证据混入。
1. 在获得授权并再次fetch后，以本地develop的889a6b3为父提交承接成果；现无分叉，但真正操作前复查远程。若远程有新历史，先报告方案，不自动合并。
2. 提交1拟定chore(config): document portable dev and database setup：只纳入已审非敏感数据库公共配置、连接验证器、.gitignore/README整改和批准的环境样例/便携脚本；无业务或认证代码。
3. 提交2拟定docs(database): add approved schema and verified design baseline：冻结sql/schema.sql、sql/data.sql，审核过的需求/设计/ER图、各阶段脱敏报告，保持原稿版本及文档引用完整。
4. 提交3拟定docs(team): define module boundaries and shared conventions：三份规范和本次获审整理报告。若公共配置改动影响构建，配置提交后应有相关验证而不假称只文档提交。
5. B类工具/证据若被批准，单独测试工具PR或提交，先去除机器路径和敏感授权元数据，不能把仅在本机.tools存在的依赖当团队已具备。原始日志不删除或重写；未批准则不收录。
6. 最终以git diff --cached --name-only和逐文件内容审核allowlist，确认无C，再经用户授权提交；推送也需用户授权，本阶段不执行。

## 8. 需人工确认与风险清单
- 是否将隔离工具收录；建议批准便携只测隔离库的工具，正式初始化器保留受控用途并单独警示，不能默认运行。
- 原始SQL执行记录/详细证据是否仅本地归档；建议提交脱敏摘要和必要SQL，不直接发布SHOW GRANTS、机器路径、root元数据。
- 是否批准README、脚本、环境样例、.gitignore及含路径报告的团队可移植性修订；不批准前本报告列“暂缓”的文件不暂存。
- 如何保留并引用脱敏团队证据：若原报告链接不收录的B类原始文件，会出现断链；需在团队版本中改指脱敏证据或明确本地归档引用，不能忽略断链。
- 当前没有五业务代码，A类“正式业务源代码”仅指现有公共骨架，不伪造五模块已实现。
- 远程没有新提交，但本地大量成果尚未发布，五人无法仅拉develop获得这些成果。暂存区为空，不应误报团队基线已经同步。
- 旧历史已有机器路径，不能承诺未发生过公开；未见真实秘密，不擅自重写历史。若后续发现真实凭据，应另行撤销/轮换并处理历史，不只删文件。
- 前端包体警告及公共分页/Mapper/JSON/认证契约待办不属于本次基线文件审查已实现事项。

## 9. 完整文件清单
下列包含本次扫描118个非忽略项目文件及本报告，共119。状态表示当前已跟踪/修改/未跟踪；用途A/B不等同自动获批，标注阻断的需先处理。C类忽略产物按目录在第2节列出，不提交其内容。

|路径|Git状态|用途|当前建议|需处理位置（不回显内容）|
|---|---|---|---|---|
|.gitignore|已跟踪修改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/.env.example|已跟踪修改|B|B：待人工决定收录范围，未批准不暂存|—|
|backend/pom.xml|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/common/HealthController.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/config/DatabaseConnectionVerifier.java|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/DormitoryApplication.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/exception/BusinessException.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/exception/GlobalExceptionHandler.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/java/com/dormitory/response/Result.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/resources/application-db.yml|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/resources/application-dev.yml|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/resources/application-prod.yml|已跟踪修改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/main/resources/application.yml|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/src/test/java/com/dormitory/FoundationTest.java|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|backend/start-dev.ps1|已跟踪未改|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L1、机器路径L9|
|backend/verify-database.ps1|未跟踪|B|B：隐藏输入提示误报已排除，工具范围待审|—|
|docs/01-项目管理/GitHub仓库同步报告.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L6|
|docs/01-项目管理/GitHub仓库与分支管理说明.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L5|
|docs/02-数据库设计/数据库表结构设计.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库表结构设计.v1.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库表结构设计.v2.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库关系说明.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库环境配置说明.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L5、机器路径L6、机器路径L7、机器路径L8、机器路径L9、机器路径L11|
|docs/02-数据库设计/数据库ER图.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库ER图.v1.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/数据库ER图.v2.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/报修.mmd|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/报修.png|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/报修.svg|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/访客.mmd|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/访客.png|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/访客.svg|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/楼栋房间.mmd|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/楼栋房间.png|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/楼栋房间.svg|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/完整关系.mmd|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/完整关系.png|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/完整关系.svg|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/住宿.mmd|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/住宿.png|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/ER渲染/住宿.svg|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/02-数据库设计/MySQL约束验证测试草案.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/03-需求分析/第二轮床位与访客规则补充.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/03-需求分析/核心业务流程.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/03-需求分析/系统功能结构图.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/03-需求分析/系统需求规格说明书.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/03-需求分析/业务规则与数据约束.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/第二轮数据库设计审核报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/数据库最终整改报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/五模块课程考核映射.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/需求分析与数据库设计审核报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/正式数据库初始化报告.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|账号/授权元数据L12|
|docs/05-阶段验收/正式数据库建表前检查报告.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L29|
|docs/05-阶段验收/正式SQL生成前最终审核.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/正式SQL生成与隔离验证报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/MySQL隔离约束验证报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/05-阶段验收/MySQL隔离约束验证第二轮补测报告.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/06-开发规范/后端开发环境检查报告.md|未跟踪|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L10、机器路径L11、机器路径L25|
|docs/06-开发规范/团队统一开发规范.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/06-开发规范/五人模块代码边界.md|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/06-开发规范/GitHub团队开发基线整理报告.md|未跟踪|A|A：本次报告，待审核|—|
|docs/初始工程交付记录.md|已跟踪未改|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L5|
|docs/开发规范.md|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/开发环境说明.md|已跟踪未改|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L3、机器路径L5、机器路径L12、机器路径L15|
|docs/系统架构设计.md|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|docs/项目概述.md|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/index.html|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/package-lock.json|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/package.json|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/api/health.js|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/App.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/components/PageContainer.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/layout/MainLayout.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/main.js|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/router/index.js|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/styles/main.css|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/utils/request.js|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/views/Home.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/views/Login.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/src/views/NotFound.vue|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|frontend/vite.config.js|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|isolation-tests/final-sql/evidence/run-01/execution.md|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L15、机器路径L244|
|isolation-tests/final-sql/evidence/run-01/static-verification.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/final-sql/evidence/run-01/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/final-sql/evidence/run-02/execution.md|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L15、机器路径L244|
|isolation-tests/final-sql/evidence/run-02/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/final-sql/expected-columns.tsv|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/final-sql/FinalSqlVerifier.java|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/final-sql/generate.cjs|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L1|
|isolation-tests/mysql-v3-round2/boundary-cases.tsv|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/evidence/20261203-221558/execution.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/evidence/20261203-221558/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/evidence/20261203-auto-02/execution.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/evidence/20261203-auto-02/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/original-evidence-sha256.json|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L3、机器路径L7|
|isolation-tests/mysql-v3-round2/README.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/run-local.ps1|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3-round2/SupplementVerifier.java|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/build-fixture.cjs|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/check-cases.tsv|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/evidence/20261203-220129/execution.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/evidence/20261203-220129/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/fixture.sql|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/IsolationVerifier.java|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/README.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/mysql-v3/run-local.ps1|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/preflight-readonly/DatabasePreflight.java|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|账号/授权元数据L18|
|isolation-tests/preflight-readonly/evidence/20261203-225152/execution.md|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|账号/授权元数据L16、账号/授权元数据L18、账号/授权元数据L19、账号/授权元数据L20、账号/授权元数据L23、账号/授权元数据L25|
|isolation-tests/preflight-readonly/run-local.ps1|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/production-initialization/evidence/20261203-init-01/execution.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/production-initialization/evidence/20261203-init-01/preflight.md|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/production-initialization/evidence/20261203-init-01/summary.txt|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/production-initialization/InitializationChecks.java|未跟踪|B|B：待人工决定收录范围，未批准不暂存|—|
|isolation-tests/production-initialization/ProductionInitializer.java|未跟踪|B|暂缓：B类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L30、账号/授权元数据L16|
|README.md|已跟踪未改|A|暂缓：A类用途，但含禁止直接提交的机器路径/账号信息，须审核脱敏|机器路径L31、机器路径L33|
|sql/.gitkeep|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|sql/data.sql|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|
|sql/README.md|已跟踪未改|A|A：建议纳入基线（仍需最终清单审核）|—|
|sql/schema.sql|未跟踪|A|A：建议纳入基线（仍需最终清单审核）|—|

## 10. 停止状态
仅新增本报告；未暂存任何文件、未改已有文件、未创建/切换分支、未merge/rebase、未执行reset/clean、未提交或推送。等待审核A/B范围及整改计划后再开展实际团队基线修订。

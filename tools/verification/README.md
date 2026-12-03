# 团队验证工具（可移植副本）
这是从本地历史工具整理的团队版本，不是历史执行证据，也未在本轮重新连接数据库。原始源码和execution.md完整保留本地。

## 前置与编译
JDK17和Maven3.9.x使用PATH或本机参数配置，不使用任何预装.tools目录。从项目根目录执行：
```powershell
mvn -f tools/verification/pom.xml package
```
依赖由Maven获取：Connector/J9.4.0，类与运行依赖输出target（已忽略）。此独立pom不修改应用pom。密码在启动时隐藏输入，仅传子进程环境，不入源码/参数文件/团队文档。

## 模式与隔离
```powershell
./tools/verification/Run.ps1 -Mode Isolated -DatabaseUser <local-test-account>
./tools/verification/Run.ps1 -Mode Round2 -DatabaseUser <local-test-account> -SourceDatabase <first-round-isolated-db>
./tools/verification/Run.ps1 -Mode FinalSql -DatabaseUser <local-test-account>
./tools/verification/Run.ps1 -Mode ReadOnly -DatabaseUser <local-readonly-account>
```
占位参数必须替换成本机私有配置，不提供默认账号或口令。JDK可用-JdkHome指定；构建前Maven也可在IDE中指定。-ValidateOnly只验证参数和JDK，不连库。
前三种模式创建随机独立前缀测试库，代码guard拒绝正式库；Round2来源只能为smds_lab_v3_*。不删除旧库，不连接正式库测试，不擅自清理证据。ReadOnly只查询正式库，授权明细仅在内存判断，输出不含原始账号/GRANT元数据。

## 正式初始化：危险操作，独立授权，默认禁止
Initialize会修改本机正式dormitory_management，不能用于日常测试或应用启动。只能在用户再次明确授权且目标为空时使用：
- 命令必须显式-Mode Initialize及-AuthorizeProductionInitialization；
- 还须在本地输入完整确认短语；
- Java入口再次校验独立授权环境标记；不是只依赖脚本按钮；
- 再核对正式SQL哈希、版本、权限、空库和活动会话，任一不符即停止；
- MySQL客户端由PATH或-MySqlClient指定，无个人安装路径。
禁止复用本机原始初始化器作为默认测试入口，不绕过三层门禁。当前正式库已初始化，因此不可再次初始化。工具不会为重跑删除任何表或数据库。

## 收录内容和证据
java为整理源码，cases为审核测试夹具/TSV，baseline-show-create.txt为去除行数据后的已验证结构基线。summaries只保存历史运行的脱敏计数与结论，非完整原execution.md。manifest-sha256.json使用相对路径记录原始文件哈希，不包含个人路径。
运行输出统一写evidence.local（忽略），不得直接提交原日志/授权信息；新增结论应审核脱敏摘要。历史失败不得改成通过。工具可编译不等于本轮重跑数据库测试通过。

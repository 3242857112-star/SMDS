> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/05-阶段验收/正式SQL生成与隔离验证报告.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# 正式SQL生成与隔离验证报告
日期：2026-12-03（Asia/Shanghai）。结论：正式文件已生成；最终全新隔离库实际导入及188项检查全部通过、0失败。仅等待人工审核，不执行正式库建表。

## 交付文件
- [schema.sql](../../../sql/schema.sql)：仅正式九表DDL与用途说明，无CREATE DATABASE/USE、DROP、TRUNCATE、测试探针或测试数据、连接凭据；由调用方先选择经授权的空数据库。
- [data.sql](../../../sql/data.sql)：九表虚构演示数据，显式列名、START TRANSACTION/COMMIT，不包含生成列INSERT或公开默认登录口令。
- 本报告。验证工具和证据单独位于isolation-tests/final-sql，不混入sql初始化目录。

## 结构生成基线与核对
schema.sql的九段CREATE TABLE正文逐字来自已审核v3及通过隔离验证的定义，未修改类型、长度、空值、默认、FK/索引/CHECK表达式。九表顺序：sys_user→building→room→accommodation→accommodation_log→repair→repair_log→visitor→visitor_log。
实际元数据确认102列、9主键、22外键（全部RESTRICT/RESTRICT）、7唯一索引、23普通索引、25CHECK、3STORED生成列，九表InnoDB/utf8mb4_0900_ai_ci。逐一核对102列的实际column_type、is_nullable、column_default、生成列属性及id自增；22外键逐一检查孤儿行与索引首列覆盖。
实际SHOW CREATE TABLE逐表与原先已验证的结果比较，除初始化数据使AUTO_INCREMENT下一个值变化外，9/9一致。实际CHECK完整表达式、唯一/普通索引及FK定义包含在此比对中，不仅比较数量。第二次最终导入的9段SHOW CREATE与第一次最终导入完全相同。
两个SQL文件SHA256：
- schema.sql：f679050ba93d0cbc8f88d2f309c9cf760c6fdfb05a4540bf18405c9b0ef5570e
- data.sql：e30483ffaad811d8ebd6ccb38764c505188640a01ccfd7793cdae454da85e9e7

## 数据设计与实际数量
|表|要求|实际|主要覆盖|
|---|---|---|---|
|sys_user|12|12|1管理员、2宿管、9学生；lab_账号、LAB编号、虚构姓名，电话NULL|
|building|2|2|两名不同主责宿管|
|room|6|6|4可用、1维修、1停用；均capacity4，四间可用房各1人|
|accommodation|8|8|4 ACTIVE、2 CHECKED_OUT、2 TRANSFERRED|
|accommodation_log|10|10|6 CHECK_IN、2 TRANSFER、2 CHECK_OUT|
|repair|5|5|五状态各一|
|repair_log|12|12|各单完整提交/处理/确认或取消链|
|visitor|4|4|REGISTERED、INSIDE、LEFT、CANCELLED各一|
|visitor_log|3|3|INSIDE单1次ENTER，LEFT单ENTER/LEAVE各1次|
初始学号/工号统一LAB命名空间，未改变identity_no唯一设计。住宿旧新段及日志时间对应，跨栋调宿日志由管理员执行。报修提交时刻落在对应学生的住宿时段内；取消报修发生在退宿之前。访客创建、预计访问和实际进出/取消时间有序。

## BCrypt和凭据处理
每位虚构用户使用独立随机测试口令，bcryptjs 3.0.3生成cost=10的合法BCrypt哈希，生成时逐个compare自检成功，原始随机口令不输出、不落文件，生成后丢弃。数据库导入后实际验证12个哈希格式正确、互不相同。
这些账户没有可公开使用的默认登录口令。未来需要登录演示，应另行在本地经授权设置测试口令；本次没有开发认证或重置密码功能。
没有把MySQL真实口令或Token写入SQL、生成器、报告或Git；连接口令只传临时验证子进程环境，运行后清除。SQL哈希只是测试用户随机口令哈希，不能用于MySQL连接。

## 全新隔离库实际执行
运行1：smds_final_sql_20261203_224318_5b95e98f，实际执行本次schema.sql和data.sql，180检查通过。
随后补充日志操作者数据范围、报修日志时间、访客版本与时间8项检查；运行2创建另一个全新库smds_final_sql_20261203_224537_e7831dab，重新执行同一最终文件，188检查通过、0失败。
保留两次运行证据与数据库，未删除或复用旧fixture库，未用旧“通过”代替本次导入。执行只选择随机新库，不选择正式dormitory_management。
数据文件实际逐语句执行：JDBC关闭自动提交，执行文件START TRANSACTION、各INSERT和COMMIT；验证器在导入异常时显式ROLLBACK并停止。实际两次均无导入错误。data.sql本身不能替任意SQL客户端保证遇错自动停，不能使用--force后继续COMMIT。
DDL有隐式提交，异常也不会自动撤销之前已创建的表，调用方须使用空隔离库并遇错停；本次没有异常建表。

## 检查结果明细
188项包括：基础结构元数据10项、列逐项102项、演示行数9项、22孤儿引用及22外键首列索引共44项，以及23项数据/业务一致性断言。以下均针对实际导入数据执行：
- 22种孤儿引用均0；同学生重复ACTIVE、同房床重复ACTIVE均0。
- 每房occupied_count等于ACTIVE行数；所有住宿床号不超过该房capacity。
- ACTIVE三生成列等于基础字段，历史三生成列全部NULL；INSERT未写生成列。
- 住宿日志学生、from/to房床、source旧记录、新旧时间一致，入住/退宿/调宿事件数量完整。
- 报修提交对应有效住宿；日志前后状态连续、最终状态等于主单、version等于状态变更次数，SUBMIT/START/CONFIRM时间对应主表；操作者身份及楼栋范围匹配。
- 访客登记/实际进入对应住宿；主状态与日志数量及ENTER/LEAVE时间相同；取消无进出日志；进出操作人为本栋宿管/管理员，版本与演示动作次数一致。
- 楼栋关联宿管身份正确，住宿者均有效学生；住宿日志操作者具备原/目标楼栋范围或管理员身份。
- 12BCrypt哈希格式正确且独立，无真实姓名、电话、身份证号或可复用默认口令。
这些断言证明演示数据相互一致，不代表真实业务Service已经实现认证、权限或并发保护；不将正确初始化数据误认为数据库自动强制全部跨表业务规则。

## 完整执行证据与辅助文件
- [最终188项运行记录：实际SQL、元数据、查询、演示行](../../../tools/verification/summaries/final-sql-run-02.md)
- [最终运行汇总](../../../tools/verification/summaries/final-sql-run-02.md)
- [首个180项实际导入记录](../../../tools/verification/summaries/final-sql-run-01.md)
- [静态差异与SHA256核对记录](../../../tools/verification/summaries/final-sql-run-01.md)
- [本轮验证器源码](../../../tools/verification/java/FinalSqlVerifier.java)
- [102列预期清单](../../../tools/verification/cases/expected-columns.tsv)
历史首轮execution.md与fixture.sql哈希仍与补测前一致；v1/v2原稿未修改。

## 限制与停止点
未连接/修改正式数据库、未正式部署建表、未修改九表设计或项目数据库配置，没有开发业务模块、修改Git历史、提交或推送。
普通SQL文件不是迁移/重置工具，首次空库使用；不包含自动删除、自动覆盖、关闭外键或忽略错误。未来正式库是否空、执行权限、演示数据是否需要导入必须人工确认。
此前课程解释和编号唯一空间事项不因SQL导入通过而获得教师认可；本轮保持已批准v3设计不变。
生成与隔离验证完成后已停止，等待人工审核。没有执行正式dormitory_management中的任何DDL/DML。

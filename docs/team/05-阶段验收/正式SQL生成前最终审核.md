> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/05-阶段验收/正式SQL生成前最终审核.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# 正式SQL生成前最终审核
日期：2026-12-03（Asia/Shanghai）。阶段：生成准备，仅本报告；结论：已验证九表结构可作为正式DDL生成基线，但须人工确认本报告的生成/初始化策略后才生成文件，更不等于获准执行正式建表。

## 1. 审核材料与方法
基准为《数据库表结构设计.md》最终整改v3节、《数据库ER图.md》v3和不变的 isolation-tests/mysql-v3/fixture.sql。
只读取本地资料，不连接任何MySQL实例。本次逐字段静态比对102列类型（长度、unsigned）、可空性和默认值，核对PK、FK、全部索引、CHECK及建表顺序；逐表与ER字段匹配。两轮execution.md保存的九段CREATE TABLE分别按空白规范化后，与当前夹具9/9全部相同；不是比较整份日志与SQL文件（日志含围栏和结果）。
首轮execution.md和fixture.sql与第二轮前保存的SHA256均一致，未修改历史证据。夹具SHA256：9A62CB18AB4E3707A9387E3628E0366787F17683A975540B8133627C4521A0C7。
本次未重测数据库，实际结果引用原证据；未来生成后的正式文件应重新差异审核和独立干净库验证，不以本报告替代。

## 2. 九表结构核对结果
|表|列数|主键数|外键数|唯一索引数（不含PK）|普通索引数|CHECK数|核对结论|
|---|---|---|---|---|---|---|---|
|sys_user|10|1|0|2|1|2|字段类型、默认、空值、ER一致|
|building|8|1|1|1|1|1|一致|
|room|10|1|1|1|1|5|一致|
|accommodation|13|1|3|2|3|3|一致，含3个STORED生成列|
|accommodation_log|13|1|6|0|6|3|一致，source/from/to可空组合有CHECK|
|repair|15|1|3|0|3|5|一致，处理人/时间状态组合有CHECK|
|repair_log|9|1|2|0|2|2|一致，含日志转换矩阵CHECK|
|visitor|17|1|4|0|4|3|一致，包含取消三个字段|
|visitor_log|7|1|2|1|2|1|一致|
|合计|102|9|22|7|23|25|九表无多余辅助表|
计数依据为已经实际执行的夹具，不把两张第二轮CHECK探针表计入正式九表。字段全清单仍以表结构设计和本地fixture.sql为准。

### 类型、空值、默认和主键
- 九表id均BIGINT有符号、NOT NULL、AUTO_INCREMENT PRIMARY KEY；所有引用和生成ID列同为有符号BIGINT，没有unsigned FK/父键类型冲突。
- 床号、容量、人数为SMALLINT UNSIGNED；floor_no为有符号SMALLINT，允许-5；version为INT UNSIGNED，默认0。
- DATETIME(3)精度一致。created_at默认CURRENT_TIMESTAMP(3)，非日志表updated_at同样有插入默认；updated_at没有ON UPDATE，必须应用更新。三个日志只有created_at与业务operated_at，没有updated_at。
- 业务枚举采用VARCHAR而非MySQL ENUM，并由CHECK约束；JSON图片可空。无真实密码或API Key默认值，password_hash必填且无默认。
- ACTIVE生成列以CASE status='ACTIVE'返回student_id/room_id/bed_no，其他状态NULL；三个字段可空，STORED，不能由INSERT/UPDATE直接赋业务值。
- 整数默认在夹具里写成'0'，MySQL按数值类型解释为0；正式DDL可保留原字面以减少差异，不作无关重写。
- 表结构中“无默认”不是DEFAULT NULL：非空必填字段仍无默认；不允许生成器自动补空字符串或0。用户表主数据字符串长度与ER逐字段一致。

## 3. 外键依赖与建表顺序
推荐使用已经验证的顺序：
1. sys_user
2. building
3. room
4. accommodation
5. accommodation_log
6. repair
7. repair_log
8. visitor
9. visitor_log

|子表|父表及列（均引用父id）|
|---|---|
|building|sys_user：manager_id|
|room|building：building_id|
|accommodation|sys_user：student_id、operator_id；room：room_id|
|accommodation_log|accommodation：accommodation_id、source_accommodation_id；sys_user：student_id、operator_id；room：from_room_id、to_room_id|
|repair|sys_user：student_id、handler_id；room：room_id|
|repair_log|repair：repair_id；sys_user：operator_id|
|visitor|sys_user：student_id、registered_by、cancelled_by；room：room_id|
|visitor_log|visitor：visitor_id；sys_user：operator_id|
无循环依赖。source_accommodation_id并不是住宿主表的自引用，指向已经创建的accommodation；空值合法性由日志形状决定。全部22FK为RESTRICT/RESTRICT，无级联删除/更新，无关闭FOREIGN_KEY_CHECKS的必要。

## 4. 索引与CHECK核对
索引命名与v3统一：PRIMARY、uk_*、idx_*；FK命名fk_<表>_<列>，CHECK为ck_*。夹具内约束名称无重名、无超64字符名称。22FK均至少有一个自身列为首列的索引，不拿生成列索引替代基础FK索引。
7唯一索引：
- sys_user：uk_sys_user_username(username)、uk_sys_user_identity(identity_no)。
- building：uk_building_code(code)。
- room：uk_room_number(building_id,room_no)。
- accommodation：uk_accommodation_active_student(active_student_id)、uk_accommodation_active_bed(active_room_id,active_bed_no)。
- visitor_log：uk_visitor_log_action(visitor_id,action)。
23普通索引与v3清单一致；room的building/status和visitor_log的visitor/time/id是查询用途索引，FK虽已被联合唯一覆盖，仍按已确认设计保留，不擅自删除。active_room_id或active_bed_no均不单独唯一。

|CHECK组|数量|已核实定义|
|---|---|---|
|sys_user|2|role、status枚举|
|building|1|status枚举|
|room|5|状态、类型、容量1..16、人数0..capacity、楼层-5..100|
|accommodation|3|状态、床号1..16、状态与退宿时间空值/先后关系|
|accommodation_log|3|动作枚举、CHECK_IN/OUT/TRANSFER字段形状、原新床号范围|
|repair|5|类别、状态、时间顺序、处理人/状态/时间形状、图片JSON数组且最多5个|
|repair_log|2|动作枚举、before/after/action合法组合|
|visitor|3|状态、进出时间形状、取消三字段与CANCELLED互斥|
|visitor_log|1|ENTER/LEAVE枚举|
25CHECK定义与已执行夹具相同。正式DDL必须原样保留IS NULL/IS NOT NULL组合，不能“简化”造成UNKNOWN放行；CHECK不跨表查询，不将应用约束擅自改为触发器。

## 5. 两轮证据核实
首轮：80通过、2失败；九表、22FK和22索引覆盖实际通过，25CHECK创建成功，其中23个具名拒绝测试通过。两个错误状态被3819拒绝，但先命中了重叠约束，原指定名称断言失败；首轮记录仍为失败，不能覆盖。
第二轮：69通过、0失败。独立表分别使用原元数据并经SHOW CREATE TABLE交叉核实的ck_repair_status/ck_visitor_status表达式，全部合法状态接受，INVALID准确命中目标名称；NULL拒绝归属NOT NULL，不算CHECK验证。
重现原结构时报修先命中ck_repair_shape、访客先命中ck_visitor_cancel，根因已记录。52边界、同房换床完整TRANSFER快照、学生跨两不同房间的两个真实会话补测通过。单会话68案例均显式ROLLBACK并全表快照相等；并发A提交/B回滚分开核对。
不能将80+69简单称为149个独立业务验收点，包含重叠、根因复现及应用边界用例。未完整穷举所有约束输入组合、全部父表RESTRICT行为或真实Spring Service权限/事务。

## 6. 命名和实体映射检查
当前尚无九表业务Entity，故能检查的是未来映射方案和数据库定义，无实际业务映射可宣称测试通过。
- @TableName显式指定sys_user等准确名称，避免类名推导成错误表名；既有map-underscore-to-camel-case=true可将student_id映射studentId。
- id使用Long及@TableId(type=IdType.AUTO)，不依赖MyBatis-Plus默认ASSIGN_ID覆盖AUTO_INCREMENT。JS接口Long ID用字符串策略，单独审核实现。
- activeStudentId/activeRoomId/activeBedNo应只读，配置insertStrategy/updateStrategy NEVER或查询VO单独承接，不能把生成列作为普通写字段。
- SMALLINT UNSIGNED用Integer，INT UNSIGNED version用Long或保证Java Integer不溢出的范围策略，不能用Java Short映射可能达到65535的通用无符号列而不声明约束；本设计床号容量上限16仍建议Integer统一。
- DATETIME(3)用LocalDateTime，不错误当自带时区Timestamp；接口统一Asia/Shanghai，日期精度3位。Date格式旧配置不能自动证明JavaTime行为，后续需实测。
- status/action/category保持明确字符串枚举，禁止用Java ordinal序号入库。默认不区分大小写排序规则也影响CHECK比较，应用应强制规范大写，不声称DB严格拒绝所有小写状态。
- JSON字段须JSON TypeHandler/明确序列化，不能默认直接映射List<String>成功；CHECK只验证数组类型/长度，不保证每个成员为字符串或安全资源地址。
- passwordHash不进入VO；DTO不接受occupiedCount、操作人、日志快照、版本自增或生成列作为可信输入。无@TableLogic字段，不能启用不存在deleted列的逻辑删除映射。
字段name/action/status/version在正式SQL与手写XML建议统一使用反引号包围标识符以避免解析/保留词歧义；这是引用方式，不更改字段名。多个FK指sys_user时XML必须使用不同别名，不把student和operator混淆。

## 7. 潜在风险与未解决事项
1. 楼栋只有公共sys_user外向FK的课程认可、跨表事务是否必须涉及其他业务主表，仍待真实教师确认，不由DDL测试替代。
2. identity_no全局唯一仍沿用已测设计；学号工号能否重号待校方确认。若需变更，不在生成时偷偷改为(role,identity_no)，须另审。
3. occupied_count与ACTIVE行数、跨表床号<=capacity、学生/管理角色、日志快照及业务状态边由Service事务负责。FK/CHECK不自动保障；真实业务未开发。
4. 访客取消采用主表三字段、不写进出日志；一访问单一次ENTER/LEAVE。禁止因为初始化方便而添加多次进出或取消伪日志。
5. DDL隐式提交，九表创建中断可能留下部分表，不能声称ROLLBACK能恢复建库建表。生成后的执行流程须空库检查、遇错停、不删表重试。
6. 现有正式库是否为空/是否已有其他对象本轮未连接检查；未来执行前须单独授权只读核对。不能仅凭之前“未建表”假设现在仍空。
7. 演示数据对公开仓库的安全策略、ID分段、脚本首次运行策略须用户确认。MySQL root只用于本地管理，不写入data.sql或成为应用默认凭据。
8. 历史文档含阶段性旧状态，生成说明应指向本审核/v3/最新数据库验证报告，不据旧README的DB_URL等陈述重配正式工程。

## 8. schema.sql生成计划（尚未生成）
审批后目标文件sql/schema.sql，只含经过审核的九表DDL，不混入独立CHECK探针、lab前缀库名、测试类、错误注入、DROP/TRUNCATE/清理脚本或个人连接凭据。
1. 冻结上述夹具SHA256、102字段/9PK/22FK/7UK/23普通索引/25CHECK作为自动核对基线，保留完整表达式、空值、默认和STORED规则。
2. 文件头注明MySQL8.0.45/InnoDB/utf8mb4/utf8mb4_0900_ai_ci、版本、首次安装用途、非迁移非重置脚本，且说明DDL不具备整体回滚。
3. 计划创建目标dormitory_management（不存在时才建），已有库先核对字符集排序规则与空库。是否采用CREATE DATABASE IF NOT EXISTS须人工确认；该语句不能保证现存库结构正确，不自动ALTER。
4. 仅经未来单独授权后才USE目标库；九表顺序如第3节。表创建不使用IF NOT EXISTS掩盖同名旧结构，不自动变更既有表，不关闭外键/CHECK，不使用IGNORE。
5. 数值/字符串/时间默认和索引名称保持已测语义；生成SQL差异审核应忽略注释/空白/反引号，不忽略约束、类型或NULL差异。
6. 最终文件生成后先在另一个全新隔离库验证实际输出文件而不是只重跑旧fixture，保存SHOW CREATE TABLE/元数据差异与错误结果。正式库执行是后续单独审批，不包含在生成许可内。
7. 若中途中断，停止并报告已创建对象；不自动DROP、覆盖或接着跑data.sql。

## 9. data.sql设计方案（尚未生成）
仅课程本地演示数据，全部虚构。与schema.sql分离，禁止从现有正式/个人数据库导出。执行前确认新九表无数据，避免与用户数据或自增ID冲突；不使用REPLACE、INSERT IGNORE、ON DUPLICATE KEY UPDATE，重复执行应停止而不是覆盖。

|表|拟定行数/场景|关联与核对|
|---|---|---|
|sys_user|12：1 ADMIN、2 DORM_MANAGER、9 STUDENT|账号lab_*、身份LAB_*，非真实姓名/电话；角色与启用状态一致|
|building|2栋|各关联一名宿管|
|room|6间，每栋3间，capacity=4|包含AVAILABLE、MAINTENANCE、DISABLED；占用只在AVAILABLE房间，停用/维修房间无ACTIVE|
|accommodation|8段：4 ACTIVE、2 CHECKED_OUT、2 TRANSFERRED|两个学生各一旧TRANSFERRED+一新ACTIVE，另两个结束住宿、两个独立ACTIVE；无重复人或床|
|accommodation_log|10条：6 CHECK_IN、2 CHECK_OUT、2 TRANSFER|调宿只写一条TRANSFER连接旧新段，不为目标段再造CHECK_IN；日志快照、时间、学生房床一致|
|repair|5单，五状态各一|提交时刻必须位于学生对应有效住宿时段；后续处理时间有序|
|repair_log|12条（1+2+3+4+2）|SUBMITTED1、PROCESSING2、PENDING_CONFIRM3、COMPLETED4、CANCELLED2；如另加REJECT循环，应明确增加对应日志而非改历史|
|visitor|4单，四状态各一|REGISTERED/INSIDE关联当前住宿；LEFT可为历史访问；CANCELLED只有取消字段，无进出时间|
|visitor_log|3条|INSIDE单ENTER1条、LEFT单ENTER+LEAVE2条，其他两单0条|

12用户中实际有住宿的6位学生、其余学生用于无住宿查询场景；四ACTIVE分布在可用房，最终每房occupied_count由这些ACTIVE推导写入，不随机填人数。状态与日志条数是本次设计计划，尚未生成或验证数据文件。
时间采用固定的虚构Asia/Shanghai业务时间，入住≤提交/访问≤退宿，REJECT保留首次processed_at，完成CONFIRM才有completed_at；所有日志的操作者和before/after正确，version与模拟的状态变更次数匹配。初始化可直接插入最终状态与完整合法日志，不声称这些行已经由Service真实执行。
密码策略建议：SQL仅含合法BCrypt格式的测试专用随机哈希，不使用真实MySQL密码、真实用户口令或可复用密钥；随机测试口令不写入SQL/报告/Git，不提供公共默认登录凭据。若需要可登录演示账号，由后续经授权的本地初始化步骤设置，不能为了方便写固定弱口令或NOT_A_LOGIN_HASH占位。是否采纳该策略需用户确认。
插入按父→子顺序，显式列清单；生成列不列入INSERT。固定虚构ID只允许首次空数据初始化，父子ID一致，之后自增从现存最大值继续，不硬编码应用ID规则。DML整体事务，遇任一错误由客户端明确ROLLBACK并停止，不能用普通SQL错误就断言已整批回滚；提交前检查人数、唯一、所有日志快照和状态时间。
生成后在新隔离库实际导入schema.sql+data.sql，核对表计数、孤儿引用0、每学生ACTIVE<=1、每床ACTIVE<=1、床号<=容量、人数=ACTIVE行数、日志动作矩阵、各状态的审计字段和密码格式。最终data.sql验收不能复用旧测试夹具的“通过”结论。

## 10. 审核结论与停止点
已确认结构基线与两轮证据匹配，没有发现需要在本阶段更改九表设计的字段/FK命名冲突。实体映射为后续实施要求，非已有实现通过。
请人工确认：不变v3结构基线、首次空库建表策略、演示数据数量/密码与ID策略、已列应用边界及教师/编号待确认问题，然后再批准生成schema.sql/data.sql。生成许可与正式库执行许可应分开。
本次只新增本报告。没有连接/修改正式库或隔离库，没有新SQL初始化文件，没有改历史证据、Git历史、分支或提交/推送。

## 参考证据
- [完整v3结构](../02-数据库设计/数据库表结构设计.md)
- [v3 ER图](../02-数据库设计/数据库ER图.md)
- [已执行隔离夹具（仅测试用途）](../../../tools/verification/cases/fixture.sql)
- [首轮执行证据](../../../tools/verification/summaries/mysql-v3-20261203-220129.md)
- [第二轮补测证据](../../../tools/verification/summaries/mysql-v3-round2-20261203-auto-02.md)
- [第二轮补测报告](MySQL隔离约束验证第二轮补测报告.md)

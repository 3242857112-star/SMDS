> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/05-阶段验收/MySQL隔离约束验证报告.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# MySQL隔离约束验证报告
执行日期：2026-12-03 22:01（Asia/Shanghai）。结论：隔离验证已完成首轮，80项通过、2项失败，不能宣布全部验收通过。测试结束后停止，不生成正式SQL。

## 设计已确认
采用最终v3九表、22外键、InnoDB、utf8mb4；第一、二轮原稿保留。没有修改正式项目配置、Git历史或推送；没有开发业务Controller/Service/Mapper。

## 实际执行与隔离证据
- MySQL实际返回8.0.45。
- 唯一新建隔离库：smds_lab_v3_20261203_220129_bd52db85。CREATE DATABASE不含IF NOT EXISTS，不复用旧库；测试全过程无USE或连接dormitory_management。
- 九表DDL成功，information_schema确认9表、22外键、25CHECK，逐表SHOW CREATE TABLE已记录。生成列、索引与CHECK均来自隔离fixture.sql，不是正式初始化脚本。
- 密码由用户本机隐藏输入，仅通过验证子进程环境使用；报告无密码。不删除隔离库或既有数据，留待审核。
- [原始逐语句证据](../../../tools/verification/summaries/mysql-v3-20261203-220129.md)：完整虚构测试数据、执行SQL、affected行数、错误码、查询结果、目的/预期和实际判定。
- [运行汇总](../../../tools/verification/summaries/mysql-v3-20261203-220129.md)。工具计数82项，其中建表元数据作为1项、外键22项、索引覆盖22项、CHECK25项、单会话场景10项、双会话2项。通过数量包括测试“跨表规则未由数据库强制”的边界断言，不等于80项业务功能已实现。

## 实际测试通过
|范围|真实结果|证据边界|
|---|---|---|
|九表基础建表|9表、22FK、25CHECK元数据通过，SHOW CREATE TABLE保存|仅隔离DDL，不等于正式生产DDL批准|
|22个外键|22次将子列更新为不存在父ID均报1452|验证孤儿引用拒绝；未逐一测试父表RESTRICT删除/更新|
|22个索引覆盖|每外键均找到SEQ_IN_INDEX=1覆盖索引|证明首列覆盖，未做性能压测或冗余索引EXPLAIN|
|25个CHECK中的23个|分别命中预期具名约束并报3819|每CHECK一个主要负例，不等于穷举所有NULL和边界组合|
|生成列唯一|同人不同房、不同人同床均1062|包括非ACTIVE可空生成值与退宿再入住场景|
|住宿流程|退宿后重新入住、跨房调宿、同房换床SQL模拟通过|非实际Service；跨房日志新旧学生房床关联做了查询断言；同房换床只检查人数净零与住宿记录，未追加并验证该场景日志|
|完整事务回滚|先写住宿和房间人数，再故意触发外键错误；确认错误后先前写仍存在，显式ROLLBACK后九表快照等于执行前|未将单条SQL错误当作整体自动回滚。事务回滚不回收AUTO_INCREMENT序号，不应误判为数据丢失|
|报修REJECT循环|RESOLVE→REJECT→RESOLVE→CONFIRM，首次processed_at未变，累计5日志|SQL模拟合法边；真实角色权限、禁止非法边及CAS影响行数协议未实现验证|
|访客进出与取消|ENTER/LEAVE主表和两日志，重复ENTER日志1062；取消三个字段有值且无进出日志|不是前后端或权限验收；同一日志唯一不能代替全部状态边验证|
|双会话不同人同床|A连接103、B连接104，B在A提交前pending，提交后1062，最终1有效行/人数1|两个独立JDBC连接，实际CONNECTION_ID见原记录；pending是客户端观察，未保存服务器锁等待图|
|双会话同人不同床|A连接105、B连接106，等待后1062，最终1有效行/人数1|测试同一房间不同床；没有实际执行“同学生不同房间”的并发组合，单会话不同房已测试|

## 实际测试失败（2项）
|测试|执行SQL|预期|实际|结论|
|---|---|---|---|---|
|ck_repair_status具名验证|UPDATE repair SET status='INVALID' WHERE id=1|3819且错误约束名是ck_repair_status|3819，但错误消息未匹配指定名称|失败，不计入该CHECK独立通过|
|ck_visitor_status具名验证|UPDATE visitor SET status='INVALID' WHERE id=1|3819且错误约束名是ck_visitor_status|3819，但错误消息未匹配指定名称|失败，不计入该CHECK独立通过|
非法状态同时违反status枚举和状态相关shape/time/cancel约束；MySQL可以先报告其他约束。当前日志仅保存错误码/SQLState，未保存实际触发的约束名，因此不能断言究竟命中了哪个。失败反映测试隔离/证据不足，目前没有证据证明数据库接受非法状态或设计必须删除约束。
两项失败均执行了ROLLBACK，但工具失败分支没有再次比较九表快照，因此不得把失败项也标为“回滚快照通过”。原始失败记录完整保留，不改写为通过。

## 尚未测试与明确限制
1. 需要补测两个具名CHECK：保留本次库与原始结果，未来在新隔离夹具中隔离重叠CHECK干扰，并记录实际约束名；不能更改当前正式设计来迎合断言。该补测尚未执行。
2. 未逐项覆盖所有CHECK的NULL、上下界和正例；例如完整日志CHECK_IN/CHECK_OUT有效字段矩阵、全部时间组合、无符号负值及JSON每个成员为字符串。
3. 未验证实际Service生成住宿日志、认证/角色/楼栋数据范围、非法报修/访客状态边、日志不可编辑/删除。CHECK只能约束行内状态形状，不能限制合法旧状态→新状态。
4. room.occupied_count与ACTIVE行数、日志学生/房床跨表一致性由应用事务负责。专门负例表明直接SQL可以在不违反行内CHECK时写成不一致，测试随后回滚；这是v3已知边界，不是声称数据库自动保障这些规则。
5. 双会话使用唯一约束竞争，不等于已测试未来Service锁定顺序、死锁恢复、退宿调宿并发或Spring异常传播。并发成功写未追加入住日志，只用于数据库竞争与计数测试。
6. 未测试真实应用中的故障注入，事务演示为JDBC显式事务；未做全部日志/主表在每个故障位置的逐点回滚测试。
7. 本次没有采集终端截图。已有机器可读汇总、两个实际连接ID和逐SQL文本证据；截图项标为未采集，不伪造截图。

## 需要修改设计的问题
本轮未发现必须推翻九表或22FK的DDL兼容性问题。需确认数据库与Service职责边界被接受：若要求数据库本身强制跨表计数/历史日志一致或全部状态转换，需要另审触发器/约束架构，当前不擅自新增。
正式SQL生成前应先补齐测试证据，而非仅依据80项通过就批准上线；楼栋外向FK课程解释、跨模块事务课程解释、学号工号唯一空间仍属于此前待真实确认事项，数据库测试不能替教师决策。

## 下一步（等待用户最终审核）
本轮测试已停止。保留隔离库和原始证据；未自动补测、未生成正式schema.sql/data.sql、未提交或推送GitHub。用户审核失败项和覆盖缺口后决定是否批准针对性补测。

## 逐项测试索引
下表为原始execution.md的自动摘录。每项完整测试数据与SQL在同名章节可查；不能用本表替代原始证据。
|测试项|目的/预期|实际判定|结果说明|
|---|---|---|---|
|FK fk_accommodation_operator_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_operator_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_room_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_room_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_student_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_student_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_accommodation_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_accommodation_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_from_room_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_from_room_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_operator_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_operator_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_source_accommodation_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_source_accommodation_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_student_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_student_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_accommodation_log_to_room_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_accommodation_log_to_room_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_building_manager_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_building_manager_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_repair_handler_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_repair_handler_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_repair_room_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_repair_room_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_repair_student_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_repair_student_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_repair_log_operator_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_repair_log_operator_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_repair_log_repair_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_repair_log_repair_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_room_building_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_room_building_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_cancelled_by|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_cancelled_by|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_registered_by|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_registered_by|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_room_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_room_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_student_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_student_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_log_operator_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_log_operator_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|FK fk_visitor_log_visitor_id|不存在的父ID必须1452，九表回滚快照相同|通过|结果：PASS，九表回滚后快照一致|
|INDEX fk_visitor_log_visitor_id|存在首列覆盖索引|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_sys_user_role|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_sys_user_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_building_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_room_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_room_room_type|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_room_capacity|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_room_occupied|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_room_floor|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_bed|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_times|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_log_action|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_log_shape|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_accommodation_log_beds|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_category|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|失败|结果：FAIL Exception: Expected named CHECK was not observed: 3819|
|CHECK ck_repair_times|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_shape|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_images|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_log_action|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_repair_log_transition|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_visitor_status|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|失败|结果：FAIL Exception: Expected named CHECK was not observed: 3819|
|CHECK ck_visitor_times|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_visitor_cancel|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|CHECK ck_visitor_log_action|指定CHECK被触发，3819且约束名一致，显式回滚九表不变|通过|结果：PASS，九表回滚后快照一致|
|duplicate active student|同学生不同房1062|通过|结果：PASS，九表回滚后快照一致|
|duplicate active bed|不同学生同房床1062|通过|结果：PASS，九表回滚后快照一致|
|checkout and reenter|结束后同床再次入住，历史保留|通过|结果：PASS，九表回滚后快照一致|
|cross-room transfer|旧TRANSFERRED、新ACTIVE、两计数及日志一致|通过|结果：PASS，九表回滚后快照一致|
|same-room bed change|同房换床计数净零，旧记录保留|通过|结果：PASS，九表回滚后快照一致|
|statement failure is not transaction rollback|先写人数及住宿后失败；显式ROLLBACK并比较九表|通过|结果：PASS，九表回滚后快照一致|
|repair REJECT cycle|RESOLVE→REJECT→RESOLVE→CONFIRM，首次时间保留且日志完整|通过|结果：PASS，九表回滚后快照一致|
|visitor ENTER LEAVE|两状态变更与两日志同事务|通过|结果：PASS，九表回滚后快照一致|
|visitor cancellation|REGISTERED取消，三字段必填无进出日志|通过|结果：PASS，九表回滚后快照一致|
|boundary: cross-table checks not DB-enforced|允许直接SQL写错快照/人数说明应用边界，最终回滚|通过|结果：PASS，九表回滚后快照一致|
|双会话 不同人同床||通过|结果PASS；两个独立会话，提交后验证行数与计数。pending标志是客户端观察，不替代服务器锁监控。|
|双会话 同人不同床||通过|结果PASS；两个独立会话，提交后验证行数与计数。pending标志是客户端观察，不替代服务器锁监控。|
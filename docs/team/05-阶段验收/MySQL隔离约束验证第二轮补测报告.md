> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/05-阶段验收/MySQL隔离约束验证第二轮补测报告.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# MySQL隔离约束验证第二轮补测报告
执行日期：2026-12-03（Asia/Shanghai）。结论：本轮69项通过、0项失败；测试结束停止，等待最终审核，不生成正式SQL。

## 原测试失败与本轮准备阶段异常（均保留）
首轮80通过、2失败记录没有改写。原测试status='INVALID'同时违反多个CHECK，不能据3819认定指定CHECK独立通过。
本轮首次运行20261203-221558在准备阶段1064退出，尚未执行测试（0/0不代表通过）：information_schema.CHECK_CLAUSE返回转义引号，直接拼接DDL产生语法错误。已保留该次execution.md和两个空隔离库，不删除或复用。
修复仅限测试工具：保留RAW定义记录，规范化元数据转义引号，并要求解码后的表达式逐字出现在原表实际SHOW CREATE TABLE结果中，之后才复制入新探针表。没有修改九表设计或放宽断言。

## 实际运行环境与隔离
- MySQL实际版本：8.0.45；InnoDB。
- 本轮九表测试库：smds_lab_v3r2_20261203_221936_55ce1011。
- 独立CHECK库：smds_lab_v3r2_20261203_221936_55ce1011_checks，仅两张探针表，每表只有指定CHECK与必要PK/NOT NULL，无shape/times/cancel。
- 原首轮库仅用于读取实际CHECK定义与SHOW CREATE TABLE，不写入；未连接正式dormitory_management执行测试。
- 第一轮execution.md及fixture.sql与original-evidence-sha256.json逐一哈希复核相同。原库和所有失败准备库均保留。
- 未修改项目正式配置、Git分支/历史；无业务代码、无schema.sql/data.sql、无提交/推送。密码仅临时进程环境传入，结束清除，未写入测试代码、文件或报告。

## 第二轮独立CHECK结果
|目标CHECK|合法状态全部测试|非法状态实际错误|NULL测试|结论|
|---|---|---|---|---|
|ck_repair_status|SUBMITTED、PROCESSING、PENDING_CONFIRM、COMPLETED、CANCELLED全部接受|3819 / HY000，Check constraint 'ck_repair_status' is violated.|1048 / 23000，Column 'status' cannot be null，明确属于NOT NULL|独立CHECK通过|
|ck_visitor_status|REGISTERED、INSIDE、LEFT、CANCELLED全部接受|3819 / HY000，Check constraint 'ck_visitor_status' is violated.|1048 / 23000，Column 'status' cannot be null，明确属于NOT NULL|独立CHECK通过|
以上13项都显式ROLLBACK后核对两张探针表快照一致，没有把NULL错误算成CHECK生效。
原九表结构重现repair非法状态，完整错误为Check constraint 'ck_repair_shape' is violated.；visitor为Check constraint 'ck_visitor_cancel' is violated.，均3819/HY000。这两项“根因复现通过”不重新计作原具名CHECK通过，独立探针结果提供了新的目标约束证据。

## 补充测试结果
### 同房换床（1项通过）
学生3原住宿id2在room2/bed1，旧记录置TRANSFERRED且checkout=2026-01-03；新住宿id100在room2/bed2，ACTIVE、checkin同刻；新增TRANSFER日志id100，source=2、target=100，from/to房间均2、原床1新床2。
JOIN断言验证新旧学生、日志学生、原新房床和业务时间一致；occupied_count与ACTIVE行数都为1。显式ROLLBACK后九表全部行快照与执行前相同。

### 跨房并发（1项通过）
实际独立连接A=180、B=181，均选择新隔离库；学生7同时尝试room3/bed1和room4/bed1。
A插id300并将room3计数加1后未提交；B先将room4房号临时改为LOSER_TEMP，再尝试id301同学生的room4住宿。
B在A提交前客户端观察pending=true；A提交后B收到1062 / 23000，完整错误指出uk_accommodation_active_student。随后B显式ROLLBACK。
最终学生7仅1条ACTIVE，id301不存在，room3人数1、room4人数0，room4房号恢复104，证明B失败前已成功的修改也确实回滚。保存并发前/后九表快照；A合法提交造成变化，不错误要求全库等于A提交前。
两个连接最终又显式ROLLBACK收尾并保存快照，未删除成功竞争数据。客户端pending不代替服务器data_lock_waits截图，未声称测试完整业务锁协议。

### 边界矩阵（52项通过）
覆盖：room容量1/16合法、0/17/NULL非法；人数等于容量合法、超容量/NULL非法；楼层-5/100/-6；住宿有效/结束checkout NULL组合、相等/逆序时间、床号16/17/NULL、NULL状态；报修首次处理/完成相等和逆序、处理中缺时间或处理人、未完成带完成时间；访客取消时间/人/原因逐项NULL及空白原因、非取消残留审计、LEFT时间NULL/相等/逆序；CHECK_IN/CHECK_OUT/TRANSFER形状正例与source、原新房床逐项缺失、自引用、床号越界。
每个拒绝均保存完整MySQL消息、错误码、SQLState、可提取的约束名；包括预期失败和意外断言失败，测试包装器均finally显式ROLLBACK并比较九表快照。本次52项均SNAPSHOT_MATCH=true。
床号16正例是对历史记录的行内上界测试，不证明房间capacity=2可入住床16；该跨表规则仍由应用检查。日志矩阵UPDATE只是隔离约束测试，不表示业务允许修改历史审计行。

## 计数与完整证据
69=独立CHECK/NOT NULL 13 + 原失败根因复现2 + 同房换床1 + 边界52 + 跨房并发1。68个单会话案例回滚后快照相同，1个并发案例按A提交/B回滚分别验证。
- [第二轮完整SQL、消息和快照](../../../tools/verification/summaries/mysql-v3-round2-20261203-auto-02.md)
- [第二轮汇总](../../../tools/verification/summaries/mysql-v3-round2-20261203-auto-02.md)
- [准备阶段1064原始记录](../../../tools/verification/summaries/mysql-v3-round2-20261203-221558.md)
- [测试工具及运行说明](../../../tools/verification/README.md)
- [52项边界SQL](../../../tools/verification/cases/boundary-cases.tsv)
- [第一轮原证据哈希](../../../tools/verification/manifest-sha256.json)
本轮使用完整文本证据，无终端截图，未生成或伪造截图。

## 尚未测试的应用层功能
真实Service的身份认证、学生本人/楼栋权限、DTO校验、旧→新合法状态边拦截、自动生成审计快照、事务传播、业务统一锁顺序和死锁恢复均尚未实现/测试。SQL约束通过不代表上述功能通过，不在本次开发范围内。
MySQL CHECK不跨表保证房间人数与ACTIVE行数、学生身份及日志快照；前轮已证明直接SQL可写成不一致。本轮同房换床仅证明正确SQL事务可维持一致，不把正确写入误说成数据库自动强制。

## 设计结论及停止点
两个原失败的目标CHECK现已取得独立具名通过证据，根因不是非法状态被放行。本轮未要求修改正式九表设计。相关课程解释和学号/工号唯一空间仍须用户/教师确认，本轮不编造意见。
测试完成后已停止，保留所有隔离库与原始记录。等待用户审核后再决定是否进入正式SQL生成阶段；当前没有生成正式SQL。

## 逐项结果索引
完整数据和SQL见原执行记录同名章节。
|测试|预期|实际错误（负例拒绝属于预期）|回滚检查|结论|
|---|---|---|---|---|
|ck_repair_status合法 SUBMITTED|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_repair_status合法 PROCESSING|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_repair_status合法 PENDING_CONFIRM|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_repair_status合法 COMPLETED|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_repair_status合法 CANCELLED|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_repair_status独立非法值|3819且完整消息包含确切目标约束名|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_status|显式ROLLBACK后快照一致|通过|
|ck_repair_status NOT NULL|1048来源于NOT NULL，不冒称CHECK拒绝NULL|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|ck_visitor_status合法 REGISTERED|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_visitor_status合法 INSIDE|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_visitor_status合法 LEFT|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_visitor_status合法 CANCELLED|仅目标CHECK表接受合法状态||显式ROLLBACK后快照一致|通过|
|ck_visitor_status独立非法值|3819且完整消息包含确切目标约束名|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_status|显式ROLLBACK后快照一致|通过|
|ck_visitor_status NOT NULL|1048来源于NOT NULL，不冒称CHECK拒绝NULL|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|原失败根因 repair|重现重叠约束错误并保存实际名称；不计为目标CHECK通过|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_shape|显式ROLLBACK后快照一致|通过|
|原失败根因 visitor|重现重叠约束错误并保存实际名称；不计为目标CHECK通过|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|同房换床完整日志|旧新房均2，床1→2，旧TRANSFERRED、新ACTIVE、TRANSFER日志学生房床一致，人数净零||显式ROLLBACK后快照一致|通过|
|边界 房间容量下界1合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 房间容量上界16合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 房间容量0非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_room_capacity|显式ROLLBACK后快照一致|通过|
|边界 房间容量17非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_room_capacity|显式ROLLBACK后快照一致|通过|
|边界 房间容量NULL非法|拒绝非法值，错误码1048，保存完整错误并回滚|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|边界 人数等于容量合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 人数超过容量非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_room_occupied|显式ROLLBACK后快照一致|通过|
|边界 人数NULL非法|拒绝非法值，错误码1048，保存完整错误并回滚|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|边界 楼层下界合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 楼层上界合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 楼层下溢非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_room_floor|显式ROLLBACK后快照一致|通过|
|边界 有效住宿checkout为空合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 有效住宿checkout非空非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_times|显式ROLLBACK后快照一致|通过|
|边界 结束住宿checkout为空非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_times|显式ROLLBACK后快照一致|通过|
|边界 结束时间等于入住合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 结束时间早于入住非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_times|显式ROLLBACK后快照一致|通过|
|边界 床号上界16行内合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 床号17非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_bed|显式ROLLBACK后快照一致|通过|
|边界 床号NULL非法|拒绝非法值，错误码1048，保存完整错误并回滚|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|边界 住宿状态NULL非法|拒绝非法值，错误码1048，保存完整错误并回滚|MYSQL_ERROR code=1048 SQLState=23000 constraint=not_extracted|显式ROLLBACK后快照一致|通过|
|边界 报修首次处理等于提交合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 报修首次处理早于提交非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_times|显式ROLLBACK后快照一致|通过|
|边界 报修已处理无处理时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_shape|显式ROLLBACK后快照一致|通过|
|边界 报修完成时间等于处理合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 报修完成早于处理非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_times|显式ROLLBACK后快照一致|通过|
|边界 报修完成无完成时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_shape|显式ROLLBACK后快照一致|通过|
|边界 报修未完成却有完成时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_shape|显式ROLLBACK后快照一致|通过|
|边界 报修处理中无处理人非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_repair_shape|显式ROLLBACK后快照一致|通过|
|边界 访客取消缺取消时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|边界 访客取消缺取消人非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|边界 访客取消缺原因非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|边界 访客取消空白原因非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|边界 非取消状态带取消字段非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_cancel|显式ROLLBACK后快照一致|通过|
|边界 登记状态三取消字段清空合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 取消状态带进入时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_times|显式ROLLBACK后快照一致|通过|
|边界 离开时间等于进入合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 离开时间早于进入非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_times|显式ROLLBACK后快照一致|通过|
|边界 LEFT无进入时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_times|显式ROLLBACK后快照一致|通过|
|边界 LEFT无离开时间非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_visitor_times|显式ROLLBACK后快照一致|通过|
|边界 CHECK_IN字段矩阵合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 CHECK_OUT字段矩阵合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 TRANSFER字段矩阵基线合法|合法值接受且回滚快照相同||显式ROLLBACK后快照一致|通过|
|边界 TRANSFER缺source非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 TRANSFER新旧住宿相同非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 TRANSFER缺原房非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 TRANSFER缺原床非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 TRANSFER缺新房非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 TRANSFER缺新床非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 CHECK_IN带原房床非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 CHECK_OUT带新房床非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_shape|显式ROLLBACK后快照一致|通过|
|边界 日志原床0非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_beds|显式ROLLBACK后快照一致|通过|
|边界 日志新床17非法|拒绝非法值，错误码3819，保存完整错误并回滚|MYSQL_ERROR code=3819 SQLState=HY000 constraint=ck_accommodation_log_beds|显式ROLLBACK后快照一致|通过|
|同学生跨两个不同房间并发||MYSQL_ERROR code=1062 SQLState=23000 constraint=not_extracted|A提交；B回滚，房号恢复、无失败住宿、计数1/0|通过|
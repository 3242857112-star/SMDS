> **设计资料（历史快照）**。保留原审查内容，实施以正式 SQL 为准。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/02-数据库设计/MySQL约束验证测试草案.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# MySQL 8.0.45 生成列唯一约束测试草案
状态：未执行。只用于未来经批准的独立测试实例/隔离库，不连接或修改 dormitory_management。此文件是分步说明，不能整份一键运行。无正式schema.sql/data.sql。

## 隔离与前置
由用户另行授权创建全新空测试库 smds_constraint_lab_v2_20261203；若同名存在，停止，不复用、不清空、不DROP。两个会话连接同一隔离实例/库。先执行 SELECT VERSION(),DATABASE(),@@transaction_isolation;，要求版本8.0.45且当前库确为隔离库。正式库不能运行以下语句。DDL会隐式提交，不把ROLLBACK当DDL保护；本草案不包含清理或删除命令。隔离库只含虚构数字ID。

## 隔离库最小夹具（仅草案，未执行）
```sql
CREATE DATABASE smds_constraint_lab_v2_20261203 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE smds_constraint_lab_v2_20261203;
CREATE TABLE lab_user(id BIGINT PRIMARY KEY) ENGINE=InnoDB;
CREATE TABLE lab_room(
 id BIGINT PRIMARY KEY, capacity SMALLINT UNSIGNED NOT NULL,
 occupied_count SMALLINT UNSIGNED NOT NULL DEFAULT 0,
 CHECK(capacity BETWEEN 1 AND 16), CHECK(occupied_count<=capacity)
) ENGINE=InnoDB;
CREATE TABLE lab_accommodation(
 id BIGINT PRIMARY KEY, student_id BIGINT NOT NULL, room_id BIGINT NOT NULL,
 bed_no SMALLINT UNSIGNED NOT NULL, status VARCHAR(16) NOT NULL,
 check_in_at DATETIME(3) NOT NULL, check_out_at DATETIME(3) NULL,
 active_student_id BIGINT GENERATED ALWAYS AS
  (CASE WHEN status='ACTIVE' THEN student_id ELSE NULL END) STORED,
 active_room_id BIGINT GENERATED ALWAYS AS
  (CASE WHEN status='ACTIVE' THEN room_id ELSE NULL END) STORED,
 active_bed_no SMALLINT UNSIGNED GENERATED ALWAYS AS
  (CASE WHEN status='ACTIVE' THEN bed_no ELSE NULL END) STORED,
 UNIQUE KEY uk_lab_student(active_student_id),
 UNIQUE KEY uk_lab_bed(active_room_id,active_bed_no),
 KEY idx_lab_student(student_id), KEY idx_lab_room(room_id),
 FOREIGN KEY(student_id) REFERENCES lab_user(id) ON DELETE RESTRICT ON UPDATE RESTRICT,
 FOREIGN KEY(room_id) REFERENCES lab_room(id) ON DELETE RESTRICT ON UPDATE RESTRICT,
 CHECK(status IN ('ACTIVE','CHECKED_OUT','TRANSFERRED')),
 CHECK(bed_no BETWEEN 1 AND 16),
 CHECK((status='ACTIVE' AND check_out_at IS NULL) OR
       (status IN ('CHECKED_OUT','TRANSFERRED') AND check_out_at IS NOT NULL AND check_out_at>=check_in_at))
) ENGINE=InnoDB;
CREATE TABLE lab_log(
 id BIGINT PRIMARY KEY, accommodation_id BIGINT NOT NULL,
 source_accommodation_id BIGINT NULL, action VARCHAR(16) NOT NULL,
 FOREIGN KEY(accommodation_id) REFERENCES lab_accommodation(id),
 FOREIGN KEY(source_accommodation_id) REFERENCES lab_accommodation(id)
) ENGINE=InnoDB;
INSERT INTO lab_user VALUES(1),(2);
INSERT INTO lab_room(id,capacity) VALUES(10,2),(20,2);
```
用SHOW CREATE TABLE lab_accommodation检查生成表达式、STORED、两个唯一索引和FK；任一DDL失败即停止记录，不能跳过约束继续宣称通过。实际项目其余字段不在最小夹具内，本测试不等于全部业务表DDL通过。

## T1 同人重复有效入住
```sql
START TRANSACTION;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(101,1,10,1,'ACTIVE',NOW(3));
-- 下一条应1062 uk_lab_student：不同房床仍禁止同人ACTIVE
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(102,1,20,1,'ACTIVE',NOW(3));
-- 观察错误后手动执行；不要提交该事务
ROLLBACK;
```
预期回滚后表为空。1062通常只回滚失败语句，事务内前一条仍存在，必须显式ROLLBACK。不能将“报错”理解为整个事务自动回滚。

## T2 同床重复分配
同T1先插101；第二条改为(102,2,10,1,'ACTIVE',NOW(3))，应1062 uk_lab_bed，然后ROLLBACK。不同学生不同床应均成功（另一个事务插1/10/1和2/10/2后查询再回滚）。

## T3 退宿再入住且保留多段历史
```sql
START TRANSACTION;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(101,1,10,1,'ACTIVE',NOW(3));
UPDATE lab_accommodation SET status='CHECKED_OUT',check_out_at=NOW(3) WHERE id=101;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(102,1,10,1,'ACTIVE',NOW(3));
UPDATE lab_accommodation SET status='CHECKED_OUT',check_out_at=NOW(3) WHERE id=102;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(103,1,10,1,'ACTIVE',NOW(3));
SELECT id,status,active_student_id,active_room_id,active_bed_no FROM lab_accommodation ORDER BY id;
ROLLBACK;
```
预期3行，前两行生成列均NULL，最后一行有效；无唯一冲突。确认重复CHECKED_OUT历史不会被错误唯一键阻断。

## T4 调宿历史与完整回滚
```sql
START TRANSACTION;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(101,1,10,1,'ACTIVE',NOW(3));
UPDATE lab_room SET occupied_count=1 WHERE id=10;
COMMIT; -- 仅隔离库建立已入住基线
START TRANSACTION;
SELECT id FROM lab_user WHERE id=1 FOR UPDATE;
SELECT id FROM lab_room WHERE id IN(10,20) ORDER BY id FOR UPDATE;
UPDATE lab_accommodation SET status='TRANSFERRED',check_out_at=NOW(3) WHERE id=101 AND status='ACTIVE';
UPDATE lab_room SET occupied_count=occupied_count-1 WHERE id=10;
INSERT INTO lab_accommodation(id,student_id,room_id,bed_no,status,check_in_at)
 VALUES(102,1,20,1,'ACTIVE',NOW(3));
UPDATE lab_room SET occupied_count=occupied_count+1 WHERE id=20 AND occupied_count<capacity;
INSERT INTO lab_log VALUES(1001,102,101,'TRANSFER');
SELECT id,status,room_id FROM lab_accommodation ORDER BY id;
SELECT * FROM lab_room ORDER BY id;
SELECT * FROM lab_log;
ROLLBACK; -- 模拟应用在末尾抛异常后事务管理器执行回滚
SELECT id,status,room_id FROM lab_accommodation;
SELECT * FROM lab_room ORDER BY id;
SELECT * FROM lab_log;
```
事务内应两段记录、10计数0/20计数1、日志关联旧新；回滚后应仅101 ACTIVE、10计数1/20计数0、日志0行。
重复T4第二事务并COMMIT，可验证成功调宿保留101 TRANSFERRED与102 ACTIVE。这个分支会改变隔离基线；仅在其他测试结束后执行。
另做“失败语句”回滚：同样写旧新住宿和计数后插入引用不存在住宿ID的lab_log，预期1452；显式ROLLBACK后核对基线。此处证明SQL显式回滚，不能替代未来Spring @Transactional异常测试。

## T5 双会话并发同床
使用T4回滚后的基线（学生1已占10/1，20/1空），两个会话分别尝试学生1调宿与学生2入住太复杂会混合学生约束，因此使用同床10/2、两个新虚构学生3和4：先在隔离库插入lab_user 3、4并提交。
A：START TRANSACTION，插入(201,3,10,2,'ACTIVE',NOW(3))，暂不提交。
B：START TRANSACTION，插入(202,4,10,2,'ACTIVE',NOW(3))，应等待A。
A：COMMIT；B应收到1062 uk_lab_bed，B执行ROLLBACK。
查询ACTIVE按(room_id,bed_no) GROUP BY HAVING COUNT(*)>1应0行；按student_id同样0行。T5故意绕过Service计数用于唯一约束竞争测试，不能把该夹具人数用作实际业务对账结论。
另用独立空床与学生5，在两会话分别插同学生不同房，A提交后B应1062 uk_lab_student；A若回滚B允许成功，只能最终一行ACTIVE。

## T6 业务锁与人数、死锁和异常
单独新隔离夹具运行，或重新批准新名称隔离库，不能复用T5污染基线：A/B按照学生→房间锁顺序获取锁、锁后查有效住宿与床位、插入后条件更新occupied_count并写log。B在房间锁等待后必须重新检查，发现占用后回滚，不能继续减/加。
记录每条条件UPDATE影响行数，必须为1；人为在住宿后、计数后、日志前中断分别ROLLBACK。按room LEFT JOIN有效住宿聚合对账，occupied_count=COUNT(ACTIVE)，不得超capacity。锁超时1205/死锁1213时应用整个事务回滚，记录为重试/冲突，不能算两个请求都成功。

## 负例与验收记录
再验证非法状态、ACTIVE带checkout、结束状态无checkout、结束早于入住、床号0、无效学生/房间FK均拒绝；NULL状态/床号必须拒绝。床号3但房capacity2这一跨表条件当前可能被数据库接受，预期由Service拒绝，明确不是生成索引能覆盖的约束。
记录：版本、隔离库名、SHOW CREATE TABLE、会话顺序、实际错误号/键名、各阶段查询、回滚前后对照、通过/失败及原因。以上全部尚未执行，不填“通过”。用户审核并另行批准隔离测试后才运行。

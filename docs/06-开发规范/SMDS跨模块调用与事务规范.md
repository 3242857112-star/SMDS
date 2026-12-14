# SMDS 跨模块调用与事务规范

## 调用方式

接口放在能力提供方 `com.dormitory.modules.<module>.service.contract`。请求传 Long ID、枚举、不可变命令对象，结果返回不可变最小摘要或 Optional，Mapper 和 Entity 留在所有者模块。Controller 只调用本模块应用 Service。跨表展示可在本模块 XML 以已审核的只读 JOIN 实现，列出字段及别名。跨模块写必须进入所有者 Service。同一事务异常向上抛，禁止吞异常后返回成功。

|提供者|建议接口|合同|
|---|---|---|
|公共 identity|StudentLockService.lockActiveStudents(Collection<Long>)|事务内按 ID 升序锁 sys_user，验证 ACTIVE STUDENT|
|楼栋|BuildingQueryService.find(long id)|Optional 楼栋最小摘要(id, managerId, status)，查询无锁|
|房间|RoomQueryService.find(long id)、RoomProvisionService.createForBuilding(long buildingId, List<RoomSpec>)、RoomCapacityService.adjust(long roomId, int delta)|摘要包含 id/buildingId/status/capacity/occupiedCount；写命令 MANDATORY，由房间模块校验和修改|
|住宿|AccommodationQueryService.findActiveByStudent(long studentId)|Optional(id, studentId, roomId, bedNo)，普通查询不代替写路径持锁复核|
|访客|VisitorQueryService.hasInside(long roomId)、VisitorCommandService.cancelRegistered(long roomId, long operatorId, LocalDateTime now, String reason)|只读判断及 MANDATORY 基础动作，取消记录和日志同事务|
|报修|按真实消费需求定义最小摘要|通常先保留在本模块，避免通用全表接口|

楼栋批量开房由楼栋应用服务编排，房间基础开房服务不回调楼栋编排。房间停用调用访客取消；访客取消的基础动作不回调停用。入住/退宿/调宿由住宿编排，房间容量命令不反调住宿编排。报修、访客依赖父资源查询但不直接写父资源。需同时调用多个模块时，在主责应用 Service 组织，不引入独立事务管理器。

## 事务、并发和回滚

一个业务流程用同一 DataSource、SqlSessionFactory 和 Spring 事务管理器。入口方法在外部经 Spring 代理调用 `@Transactional(rollbackFor = Exception.class)`，默认 REQUIRED。基础参与命令 MANDATORY，并在关键写前调用 WriteChecks.requireWriteTransaction()。普通查询可用 `@Transactional(readOnly = true)`，分页需要一致快照时覆盖读取与 COUNT。不要在已有只读事务中改数据，不用本类自调用避开代理。日志、状态和计数同事务提交或回滚，日志不使用 REQUIRES_NEW。数据库之外的文件、网络和消息不承诺同一原子性。

全局锁序为学生 sys_user 升序 → building 升序 → room 升序 → accommodation 升序 → visitor 或 repair 升序。需要先知道父对象时先不加锁预读，按顺序锁定再复核。任何写操作在锁下重新检查角色、访问范围和最新业务状态。更新使用状态与旧 version 等条件，WriteChecks.exactlyOne 将零行转成 409。未定义通用幂等键表，不伪造跨请求的幂等保证。重复提交由动作状态、CAS 和已有唯一索引判定，前端按钮限制只改善体验。

占床依赖 active_student_id 唯一和 active_room_id + active_bed_no 唯一；锁下校验容量与父对象并保留索引兜底。同房换床和跨房调宿都必须在共享学生及房间锁内确认原房间的在内访客已离场，不能按房间是否变化豁免。CHECK_OUT/TRANSFER 保留旧记录并追加相应日志，计数变化同事务处理。报修事务中用同一时间和 version 更新主记录、追加 repair_log。访客动作只使用冻结状态边，日志与实际时间同事务；重复登记受学生锁和精确组合当前读保护。死锁或锁超时传播 409，调用端可在新事务重试经确认可重试的命令。

事务集成测试分别用外部观察连接检查成功数据、失败主表和日志快照、并发仅一名成功以及连接归还。测试外层自动回滚不等于 Service 回滚。MySQL 真实执行只能在经批准的隔离库做，禁止执行正式初始化 SQL。

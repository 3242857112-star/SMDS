# SMDS 统一 API 与数据传递规范

## 响应与接口

统一响应使用 `Result<T>(code, message, data)`，HTTP 状态与 code 一致。创建资源返回 HTTP 201，并用 `ResponseEntity.status(HttpStatus.CREATED).body(Result.created(vo))` 保持响应 code 为 201，可按接口约定添加 Location。查询和状态变更返回 HTTP 200 和 `Result.success(data)`，状态动作无需数据时使用 `Result.success(null)`。只有契约明确无响应体时才返回 HTTP 204，此时不返回 Result。访客登记返回 HTTP 201 与 `Result<VisitorVO>`，进出和取消仍返回 HTTP 200。400 参数/格式错误，401 认证无效，403 权限或 CSRF 不满足，404 资源不存在，409 业务状态、唯一键、关联或并发冲突，500 未知或连接故障。错误 data 为 null，只返回可公开提示。按现有约定区分 403/404，不通过 FK 错误提示泄露记录存在性。登录、退出、当前用户与 CSRF 契约沿用[认证接入说明](公共认证与权限体系接入说明.md)。

集合用复数英文名，例如 /api/buildings、/api/rooms、/api/accommodations、/api/repairs、/api/visitors。GET 读列表和详情，无写副作用。POST 建立资源或触发明确状态命令，例如 /api/visitors/{id}/check-in。PUT 只用于已批准的幂等完整更新。DELETE 只用于已批准的删除语义，有引用或已冻结的禁删规则时拒绝。不要用通用修改接口绕开状态机。访客只提供冻结的六个端点。

每个接口文档写明方法、路径、角色、资源范围、参数来源、DTO 字段、空值、时间、ID、响应示例、可发生的错误，以及状态命令的重复请求结果。敏感字段不出现在例子和日志中。

## 层次及数据格式

- Controller 用构造器注入本模块 Service，只做绑定、校验、响应封装。写请求用 `@Valid @RequestBody`；路径和查询参数明确校验，枚举值拒绝未定义设置。
- Request DTO 只接收允许的业务字段。可信操作者来自 CurrentUser，传入 studentId 仅是待授权目标。状态、日志操作者、审计时间和范围由服务端维护。
- VO 用显式字段及转换，不返回 Entity、password_hash、Cookie 等。ID 用 String 或单个字段的 ToStringSerializer，Java/数据库内部用 Long。用 ApiIds.parse 校验字符串范围，ApiIds.format 转为响应字符串；前端本地不要转 JS Number。total、version 等保留 JSON 数值。
- 空集合为 []，可空值为 null；未传的查询条件不等于空字符。字符串按字段业务规则 trim，电话空串按访客契约归 NULL，密码保留原值。
- LocalDateTime 使用北京时间 Asia/Shanghai 和 DATETIME(3) 约定，JSON、query 使用 `yyyy-MM-dd HH:mm:ss.SSS`。固定三位，禁止 Z、偏移或静默舍入。一次操作调用一次 `BusinessTime.now()`，主表与日志复用。时间解析错误返回 400。
- Mapper 负责参数化 SQL、字段映射和持久化，不能决定可信身份。Entity @TableName 显式表名，@TableId(type = IdType.AUTO)；JSON 和 STORED 列显式映射。日志没有 updated_at，禁止生成不存在的字段。

## 分页与权限

Controller 使用 `@ModelAttribute PageRequest page`。pageNum 默认 1，pageSize 默认 10，合法范围 1..100。非法数字、溢出或非法排序返回 400。sort 只接受 createdAt，direction 只允许 ASC 或 DESC，默认 DESC。模块 SQL 以 `q` 作为分页投影别名，必须提供 `q.created_at,q.id`。插件追加同向 id 作稳定次序，客户端永不控制 SQL 字符串。列表响应为 `PageResult<T>(records,total,pageNum,pageSize)`。超末页保留真实 total，records 为 []。

ResourceAccessService.filter() 从 DataScopeService 获取可信范围。查询投影提供 scope_student_id 与 scope_manager_id，XML include `com.dormitory.common.mapper.ScopeFragments.predicate`。缺少 scope 时失败关闭。分页采用同一个 SELECT 生成数据与 COUNT，关闭 COUNT 的 JOIN 优化。列表中的业务筛选与范围同时进 WHERE。一对多先聚合成一行一个主资源；如果确需自定义 COUNT，应复用同一个 FROM/WHERE 片段和绑定对象。详情先确认存在，再调用 requireAccess。写操作事务内用锁下事实复核。楼栋、房间的 SELF 只匹配本人有效住宿并只读最小摘要，可用当前用户参数做 EXISTS/LEFT JOIN，禁止扩展到室友资料。

数据库异常只识别经过核对的厂商码和 SQLState。1062/23000、1451 或 1452/23000、1213/40001、1205/HY000 或 40001 转为 409。CAS 影响行数为 0 抛 409。未知约束或连接失败仍为 500，不把数据库异常文本回传。

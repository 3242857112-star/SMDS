# 最终候选补充 CRUD 接口

所有写接口沿用现有会话认证和 CSRF 校验。路径中的 ID 使用现有业务 ID 格式。

| 方法与路径 | JSON 请求体 | 权限及结果 |
| --- | --- | --- |
| `PATCH /api/accommodations/{id}` | `roomId`、`bedNo`、`reason` | 管理员或管理范围内的宿管。仅在住记录可更改床位，目标房间、容量和床位须通过原有调宿校验。200 返回新住宿记录，原记录和日志保留，按原事务取消关联待访。 |
| `DELETE /api/accommodations/{id}` | `reason` | 管理员或管理范围内的宿管。仅在住记录可通过退宿结束，已有进场访客时依原规则拒绝。释放床位、更新房间人数，保留历史与日志，按原事务取消显式关联的待访预约。204 无响应体。 |
| `PUT /api/repairs/{id}` | `version`、`details`（`category`、`title`、`description`、可选 `imageUrls`） | 仅提交该工单的学生可编辑待处理工单。200 返回更新后的工单及新版本，房态、维修周期和操作历史仍按原状态机管理。 |
| `DELETE /api/repairs/{id}` | `version`、`note` | 仅工单所属学生、管理员或管理范围内的宿管可撤销待处理工单。保留记录和撤销日志。204 无响应体。 |
| `PUT /api/visitors/{id}` | `version`、`visitorName`、可选 `phone`、`purpose`、`expectedAt`（`yyyy-MM-dd HH:mm:ss.SSS`） | 学生操作本人预约，宿管仅能操作管理范围内预约，管理员按现有范围操作。只修改待到访且住宿关联有效的预约，住宿 ID 保持原值，校验时间与重复登记。200 返回新版本。 |
| `DELETE /api/visitors/{id}` | `version`、`cancelReason` | 沿用预约取消权限及状态约束。仅待到访可手动撤销，保留取消原因、操作人及时间。204 无响应体。历史 NULL 预约仍排除在住宿自动取消之外。 |

DELETE 请求须发送 `Content-Type: application/json`，并携带表内 JSON 字段。写入竞争或记录当前状态禁止操作时返回 409。无权限返回 403，按现有数据范围不可见的住宿可返回 404。Spring MVC 识别到方法不受支持时返回统一 405 及 `Allow` 响应头。既有命令路径继续可用。

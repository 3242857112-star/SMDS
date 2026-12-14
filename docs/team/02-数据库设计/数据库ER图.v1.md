> **设计资料（历史快照）**。保留原审查内容，实施以正式 SQL 为准。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/02-数据库设计/数据库ER图.v1.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# 数据库ER图（审核草案）

核心及公共字段均列出。FK空值由关系端 o| 标识；同两表多角色FK合并标注，逐一映射见数据库关系说明。联合唯一约束见表结构设计。

```mermaid
erDiagram
    direction LR
    sys_user {
        BIGINT id PK
        VARCHAR username UK
        VARCHAR password_hash
        VARCHAR name
        VARCHAR identity_no UK
        VARCHAR phone
        VARCHAR role
        VARCHAR status
        DATETIME created_at
        DATETIME updated_at
    }
    building {
        BIGINT id PK
        VARCHAR code UK
        VARCHAR name
        VARCHAR address
        BIGINT manager_id FK
        VARCHAR status
        DATETIME created_at
        DATETIME updated_at
    }
    room {
        BIGINT id PK
        BIGINT building_id FK
        VARCHAR room_no
        SMALLINT floor_no
        VARCHAR room_type
        SMALLINT capacity
        SMALLINT occupied_count
        VARCHAR status
        DATETIME created_at
        DATETIME updated_at
    }
    accommodation {
        BIGINT id PK
        BIGINT student_id FK
        BIGINT room_id FK
        SMALLINT bed_no
        DATETIME check_in_at
        DATETIME check_out_at
        VARCHAR status
        BIGINT operator_id FK
        BIGINT active_student_id UK
        BIGINT active_room_id
        SMALLINT active_bed_no
        DATETIME created_at
        DATETIME updated_at
    }
    accommodation_log {
        BIGINT id PK
        BIGINT accommodation_id FK
        BIGINT source_accommodation_id FK
        BIGINT student_id FK
        BIGINT from_room_id FK
        SMALLINT from_bed_no
        BIGINT to_room_id FK
        SMALLINT to_bed_no
        VARCHAR action
        BIGINT operator_id FK
        DATETIME operated_at
        VARCHAR reason
        DATETIME created_at
    }
    repair {
        BIGINT id PK
        BIGINT student_id FK
        BIGINT room_id FK
        VARCHAR category
        VARCHAR title
        VARCHAR description
        JSON image_urls
        VARCHAR status
        BIGINT handler_id FK
        DATETIME submitted_at
        DATETIME processed_at
        DATETIME completed_at
        INT version
        DATETIME created_at
        DATETIME updated_at
    }
    repair_log {
        BIGINT id PK
        BIGINT repair_id FK
        BIGINT operator_id FK
        VARCHAR action
        VARCHAR note
        VARCHAR before_status
        VARCHAR after_status
        DATETIME operated_at
        DATETIME created_at
    }
    visitor {
        BIGINT id PK
        VARCHAR visitor_name
        VARCHAR phone
        BIGINT student_id FK
        BIGINT room_id FK
        VARCHAR purpose
        DATETIME expected_at
        DATETIME entered_at
        DATETIME left_at
        VARCHAR status
        BIGINT registered_by FK
        INT version
        DATETIME created_at
        DATETIME updated_at
    }
    visitor_log {
        BIGINT id PK
        BIGINT visitor_id FK
        BIGINT operator_id FK
        VARCHAR action
        DATETIME operated_at
        VARCHAR remark
        DATETIME created_at
    }
    sys_user ||--o{ building : manages
    building ||--o{ room : contains
    sys_user ||--o{ accommodation : student_and_operator
    room ||--o{ accommodation : houses
    accommodation ||--o{ accommodation_log : current_record
    accommodation o|--o{ accommodation_log : transfer_source
    sys_user ||--o{ accommodation_log : student_and_operator
    room o|--o{ accommodation_log : from_and_to
    sys_user ||--o{ repair : reporter
    sys_user o|--o{ repair : handler
    room ||--o{ repair : location
    repair ||--o{ repair_log : events
    sys_user ||--o{ repair_log : operator
    sys_user ||--o{ visitor : student_and_registrant
    room ||--o{ visitor : destination
    visitor ||--o{ visitor_log : entry_exit
    sys_user ||--o{ visitor_log : operator
```

完整九表图建议横向查看；业务聚焦阅读为身份/楼栋/房间→住宿及日志，或房间→报修/访客及各日志。图源码尚未通过图形渲染检查，布局须在支持 Mermaid 的阅读器中确认。

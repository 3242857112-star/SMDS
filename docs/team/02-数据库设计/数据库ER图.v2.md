> **设计资料（历史快照）**。保留原审查内容，实施以正式 SQL 为准。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/02-数据库设计/数据库ER图.v2.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# 数据库ER图（第二轮草案 v2）

原图保存在 数据库ER图.v1.md。下图逐字段列出类型、长度、主键、全部外键和每一FK对应关系；SMALLINT_UNSIGNED/INT_UNSIGNED 表示 SQL 的无符号类型。nullable 表示可空；非空FK子行必须有一个父行，可空FK子行可无父行。所有父行允许0..N子行。关系线可能密集，字段与FK清单优先核对，未完成图形渲染验收。

```mermaid
erDiagram
    direction LR
    sys_user {
        BIGINT id PK "not_null"
        VARCHAR(64) username UK "not_null"
        VARCHAR(255) password_hash "not_null"
        VARCHAR(50) name "not_null"
        VARCHAR(32) identity_no UK "not_null"
        VARCHAR(20) phone "nullable"
        VARCHAR(16) role "not_null"
        VARCHAR(16) status "not_null"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
    }
    building {
        BIGINT id PK "not_null"
        VARCHAR(32) code UK "not_null"
        VARCHAR(80) name "not_null"
        VARCHAR(255) address "not_null"
        BIGINT manager_id FK "not_null"
        VARCHAR(16) status "not_null"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
    }
    room {
        BIGINT id PK "not_null"
        BIGINT building_id FK "not_null"
        VARCHAR(20) room_no "not_null"
        SMALLINT floor_no "not_null"
        VARCHAR(20) room_type "not_null"
        SMALLINT_UNSIGNED capacity "not_null"
        SMALLINT_UNSIGNED occupied_count "not_null"
        VARCHAR(16) status "not_null"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
    }
    accommodation {
        BIGINT id PK "not_null"
        BIGINT student_id FK "not_null"
        BIGINT room_id FK "not_null"
        SMALLINT_UNSIGNED bed_no "not_null"
        DATETIME(3) check_in_at "not_null"
        DATETIME(3) check_out_at "nullable"
        VARCHAR(16) status "not_null"
        BIGINT operator_id FK "not_null"
        BIGINT active_student_id UK "nullable"
        BIGINT active_room_id "generated_composite_UK_only"
        SMALLINT_UNSIGNED active_bed_no "generated_composite_UK_only"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
    }
    accommodation_log {
        BIGINT id PK "not_null"
        BIGINT accommodation_id FK "not_null"
        BIGINT source_accommodation_id FK "nullable"
        BIGINT student_id FK "not_null"
        BIGINT from_room_id FK "nullable"
        SMALLINT_UNSIGNED from_bed_no "nullable"
        BIGINT to_room_id FK "nullable"
        SMALLINT_UNSIGNED to_bed_no "nullable"
        VARCHAR(16) action "not_null"
        BIGINT operator_id FK "not_null"
        DATETIME(3) operated_at "not_null"
        VARCHAR(255) reason "not_null"
        DATETIME(3) created_at "not_null"
    }
    repair {
        BIGINT id PK "not_null"
        BIGINT student_id FK "not_null"
        BIGINT room_id FK "not_null"
        VARCHAR(20) category "not_null"
        VARCHAR(100) title "not_null"
        VARCHAR(2000) description "not_null"
        JSON image_urls "nullable"
        VARCHAR(20) status "not_null"
        BIGINT handler_id FK "nullable"
        DATETIME(3) submitted_at "not_null"
        DATETIME(3) processed_at "nullable"
        DATETIME(3) completed_at "nullable"
        INT_UNSIGNED version "not_null"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
    }
    repair_log {
        BIGINT id PK "not_null"
        BIGINT repair_id FK "not_null"
        BIGINT operator_id FK "not_null"
        VARCHAR(24) action "not_null"
        VARCHAR(1000) note "not_null"
        VARCHAR(20) before_status "nullable"
        VARCHAR(20) after_status "not_null"
        DATETIME(3) operated_at "not_null"
        DATETIME(3) created_at "not_null"
    }
    visitor {
        BIGINT id PK "not_null"
        VARCHAR(50) visitor_name "not_null"
        VARCHAR(20) phone "nullable"
        BIGINT student_id FK "not_null"
        BIGINT room_id FK "not_null"
        VARCHAR(255) purpose "not_null"
        DATETIME(3) expected_at "not_null"
        DATETIME(3) entered_at "nullable"
        DATETIME(3) left_at "nullable"
        VARCHAR(16) status "not_null"
        BIGINT registered_by FK "not_null"
        INT_UNSIGNED version "not_null"
        DATETIME(3) created_at "not_null"
        DATETIME(3) updated_at "not_null"
        DATETIME(3) cancelled_at "nullable"
        BIGINT cancelled_by FK "nullable"
        VARCHAR(255) cancel_reason "nullable"
    }
    visitor_log {
        BIGINT id PK "not_null"
        BIGINT visitor_id FK "not_null"
        BIGINT operator_id FK "not_null"
        VARCHAR(16) action "not_null"
        DATETIME(3) operated_at "not_null"
        VARCHAR(255) remark "nullable"
        DATETIME(3) created_at "not_null"
    }
    sys_user ||--o{ building : manager_id
    building ||--o{ room : building_id
    sys_user ||--o{ accommodation : student_id
    room ||--o{ accommodation : room_id
    sys_user ||--o{ accommodation : operator_id
    accommodation ||--o{ accommodation_log : accommodation_id
    accommodation o|--o{ accommodation_log : source_accommodation_id
    sys_user ||--o{ accommodation_log : student_id
    room o|--o{ accommodation_log : from_room_id
    room o|--o{ accommodation_log : to_room_id
    sys_user ||--o{ accommodation_log : operator_id
    sys_user ||--o{ repair : student_id
    room ||--o{ repair : room_id
    sys_user o|--o{ repair : handler_id
    repair ||--o{ repair_log : repair_id
    sys_user ||--o{ repair_log : operator_id
    sys_user ||--o{ visitor : student_id
    room ||--o{ visitor : room_id
    sys_user ||--o{ visitor : registered_by
    sys_user o|--o{ visitor : cancelled_by
    visitor ||--o{ visitor_log : visitor_id
    sys_user ||--o{ visitor_log : operator_id
```

联合唯一索引：room(building_id,room_no)、accommodation(active_room_id,active_bed_no)、visitor_log(visitor_id,action)。联合键成员不标为独立UK；active_student_id为独立UK。三ACTIVE列为STORED，表达式见表结构。取消三字段为v2建议，未修改数据库。

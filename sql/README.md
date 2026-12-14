# 数据库与正式脚本

当前冻结脚本面向 MySQL 8.0.45，使用 InnoDB、`utf8mb4` 和 `utf8mb4_0900_ai_ci`。数据库名称取决于客户端选定的库以及应用的 JDBC 配置。成员部署请使用各自的独立个人测试库。

| 文件 | 用途 |
| --- | --- |
| [schema.sql](schema.sql) | 正式 DDL，建立 9 张表及 22 个外键。将它导入已选定的空库，只执行一次。 |
| [data.sql](data.sql) | 冻结的合成参考数据，包含固定 ID 和密码哈希。仅在需要复现参考数据时，在新建个人库完成 DDL 导入后执行。日常演示应按根 README 自建三角色账号。 |

脚本不负责创建或切换数据库。导入前执行 `SELECT DATABASE();` 确认目标，并保证目标库为空。不要把参考数据叠加到已有业务记录或根 README 示例的三角色种子中。

九张表为 `sys_user`、`building`、`room`、`accommodation`、`accommodation_log`、`repair`、`repair_log`、`visitor`、`visitor_log`。类型、索引、生成列和外键以 [schema.sql](schema.sql) 为准。

- [个人库、BCrypt 和首次登录](../README.md)
- [数据库设计 v1、v2 与最终实现](../docs/README.md#数据库设计版本)

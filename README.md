# SMDS 课程交付工程

使用 JDK 17、Maven 3.9.6、Node 24、npm 11 和 MySQL 8.0.45。业务入口为楼栋、房间、住宿、报修及访客。接口和数据库说明在 docs，真实验收证据在验收证据目录。

## 构建与测试

后端进入 backend，运行 mvn -Pisolated-it "-Dsmds.it.phase=A" "-Dsmds.it.real-authorized=false" clean verify。缓存齐全可加 -o。
前端进入 frontend，运行 npm ci 和 npm run build。

## 在成员自己的隔离库部署

1. 用本机管理员为本次个人演示新建空库，例如 smds_local_demo，字符集 utf8mb4，排序规则 utf8mb4_0900_ai_ci。明确选中该库后导入 sql/schema.sql。真实验收库和历史库由负责人保管。
2. 创建独立应用账号。仅授予个人库 sys_user 的 SELECT。building、room、accommodation、repair、visitor 各 SELECT、INSERT、UPDATE。accommodation_log、repair_log、visitor_log 各 SELECT、INSERT。禁止以 root 启动应用。
3. 由个人库管理员录入合成演示账号并分别使用 BCrypt 哈希，角色为 ADMIN、DORM_MANAGER、STUDENT，状态 ACTIVE，用户名与 identity_no 唯一。每个密码在本机生成，个人保管。data.sql 是冻结的参考种子，包含不可用的演示哈希，单独导入它无法登录。没有可用的默认密码。
4. 后端在新的终端配置当前进程环境。DB_HOST 与 DB_PORT 指向个人本机实例，DB_NAME 为个人空库名，DB_USERNAME 和 DB_PASSWORD 使用本地应用账号。配置 SPRING_PROFILES_ACTIVE=db，进入 backend 执行 mvn spring-boot:run。配置示例见 backend/.env.example，凭据只在本机保存。
5. 前端在另一终端进入 frontend 执行 npm run dev。访问 http://127.0.0.1:5173/login。Vite 将 /api 转发到本机 8080。演示顺序为管理员新增楼栋与初始房间、为学生办理入住、学生提交报修及登记访客、宿管处理和状态核对。房间筛选使用楼栋数字 ID。
6. 遇到 401 重新登录；403 检查角色、范围与 CSRF；409 重新查询业务状态。执行结果不明时保留信息，避免重发业务写入。

## GitHub 协作

整个压缩包可供完整运行。成员按自己的模块白名单和真实工作内容提交。公共文件由负责人统一管理。已有远程分支先检查最新提交与差异，避免覆盖。个人贡献记录须由本人实际完成与解释。

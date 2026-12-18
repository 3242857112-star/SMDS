# SMDS 宿舍管理系统 · 教师部署

[GitHub 交付分支](https://github.com/3242857112-star/SMDS/tree/release/course-final-crud-fix)。私有仓库需要读权限。固定业务基线为 `3b304484b288c20bdfba95ba1be78bf1e1cf124d`。

~~~powershell
git clone --single-branch --branch release/course-final-crud-fix https://github.com/3242857112-star/SMDS.git
Set-Location SMDS
git rev-parse HEAD
~~~

本 README 适用于包含 sql/demo/course-demo-accounts.sql 的课程交付版本。若该脚本缺失，请核对检出的分支和提交。下文命令从仓库根目录执行。

## 1. 环境

Windows PowerShell、JDK 17、Maven 3.9.x、Node.js 24 LTS、npm 11、MySQL 8.0（验收使用 8.0.45）。使用 `java -version`、`mvn.cmd -v`、`node -v`、`npm.cmd -v`、`mysql --version` 核对。下列 MySQL 示例端口为 3306，按本机实际端口填写。

## 2. 创建与初始化全新教学库

运行 `mysql --host=127.0.0.1 --port=3306 --user=root --password --default-character-set=utf8mb4`，执行下列 SQL 后用 `exit` 返回。若已存在同名库，请停下确认其来源，保留原有数据。

~~~sql
CREATE DATABASE smds_teacher_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
~~~

保持在源码根目录，用 PowerShell 依次执行：

~~~powershell
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$mysqlArgs = @('--host=127.0.0.1','--port=3306','--user=root','--password','--default-character-set=utf8mb4','--database=smds_teacher_demo')
foreach ($file in @(
    'sql/schema.sql',
    'sql/data.sql',
    'sql/migrations/20261217-stage3-repair-cycle.sql',
    'sql/migrations/20261217-stage4-visitor-accommodation.sql',
    'sql/migrations/20261217-stage4-visitor-accommodation-backfill.sql',
    'sql/demo/course-demo-accounts.sql'
)) {
    Get-Content -Raw -Encoding UTF8 -LiteralPath $file | & mysql @mysqlArgs
    if ($LASTEXITCODE -ne 0) { throw "初始化失败，请核对 $file" }
}
~~~

需要并行验收或保留旧教学库时，可使用 smds_teacher_demo_verify 等独立名称。建库、--database、GRANT 的库名、DB_NAME 和连接 URL 必须统一。应用数据库账号已存在时另选账号名，并同步 CREATE USER、GRANT 和 DB_USERNAME。演示账号脚本仅接受 smds_teacher_demo，或在其后追加下划线及由小写字母、数字、下划线组成的后缀，并核对种子用户身份。

基础脚本只用于本教学库首次初始化。回填针对导入的虚构历史数据。账号脚本复用三条种子用户的主键，保留楼栋和住宿关联。仅重复运行账号脚本会重设这三个网页密码。

初始化成功后，以同一管理账号重新进入 MySQL，创建应用连接账号及授权。

~~~sql
CREATE USER 'smds_teacher_app'@'127.0.0.1' IDENTIFIED BY RANDOM PASSWORD REQUIRE SSL;
GRANT SELECT ON smds_teacher_demo.* TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.building TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.room TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.accommodation TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.repair TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.visitor TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT, UPDATE ON smds_teacher_demo.room_repair_cycle TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT ON smds_teacher_demo.accommodation_log TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT ON smds_teacher_demo.repair_log TO 'smds_teacher_app'@'127.0.0.1';
GRANT INSERT ON smds_teacher_demo.visitor_log TO 'smds_teacher_app'@'127.0.0.1';
~~~

保存 MySQL 输出的随机连接密码，仅供后端使用。网页默认账号如下。

| 角色 | 账号 | 密码 |
| --- | --- | --- |
| ADMIN | local_admin | SmdsDemo!2026 |
| DORM_MANAGER | local_manager | SmdsDemo!2026 |
| STUDENT | local_student | SmdsDemo!2026 |

网页默认密码只限本地教学演示。将前后端绑定到 127.0.0.1，生产环境不得运行账号脚本。

## 3. 启动后端

从源码根目录新开 PowerShell：

~~~powershell
$env:SPRING_PROFILES_ACTIVE = 'db'
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = '3306'
$env:DB_NAME = 'smds_teacher_demo'
$env:DB_USERNAME = 'smds_teacher_app'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host '应用数据库随机密码' -AsSecureString)).Password
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://127.0.0.1:$($env:DB_PORT)/$($env:DB_NAME)?characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&sslMode=REQUIRED"
Set-Location backend
try {
    mvn.cmd spring-boot:run
} finally {
    Remove-Item Env:DB_PASSWORD -ErrorAction SilentlyContinue
}
~~~

后端在 http://127.0.0.1:8080，健康接口为 http://127.0.0.1:8080/api/health。用 `Invoke-RestMethod http://127.0.0.1:8080/api/health` 检查 `data.status` 为 `UP`。

## 4. 启动前端

另开 PowerShell，从源码根目录运行：

~~~powershell
Set-Location frontend
npm.cmd ci
if ($LASTEXITCODE -ne 0) { throw '依赖安装失败' }
npm.cmd run dev -- --host 127.0.0.1 --strictPort
~~~

浏览器打开 http://127.0.0.1:5173。Vite 将 `/api` 代理到 8080。生产构建命令为 `npm.cmd run build`。

## 5. 首次登录和业务验证

1. 管理员登录，打开楼栋、房间，核对示例楼栋与房间关系。
2. 退出后用宿管登录，核对授权楼栋及房间、住宿、报修、访客记录。
3. 学生登录，核对本人 102 房住宿，登记未来时间的访客预约或提交报修。
4. 宿管可以处理其授权楼栋的报修。学生可取消本人待到访预约。角色切换时使用「退出登录」，然后重新登录。

## 6. 常见问题

| 现象 | 处理 |
| --- | --- |
| GitHub 403 或仓库不存在 | 核对私有仓库读权限、Git 认证和网络。 |
| 演示脚本缺失 | 核对交付分支是否包含 sql/demo/course-demo-accounts.sql。 |
| 数据库拒绝连接或 TLS 失败 | 检查端口、应用账号随机密码、主机授权与 MySQL TLS。 |
| 表、列缺失或约束重复 | 检查库名和初始化顺序；先定位错误及已执行的步骤。 |
| 网页登录失败 | 确认执行演示账号脚本，然后用网页默认密码登录。 |
| 5173 或 8080 被占用 | 核对本机占用进程；更改后端端口时同步调整本地 Vite 代理。 |
| Maven 或 npm 下载失败 | 核对网络和代理，并检查本机 JDK、Node.js 版本。 |

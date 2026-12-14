# SMDS 课程交付工程

使用 JDK 17、Maven 3.9.6、Node.js 24、npm 11 和 MySQL 8.0.45。以下步骤从仓库根目录开始，使用普通 PowerShell 和本机独立开发库。先用 `java -version`、`mvn.cmd -v`、`node -v`、`npm.cmd -v` 核实环境。

## 项目导航

SMDS 是高校宿舍综合管理系统，包含楼栋、房间、住宿、报修、访客五个业务模块，以及公共登录认证与权限控制。当前文档依据 2026-12-15 的 `develop` 基线 `206b7341f01279c2221b3ed962e7bd3b87fb22a2` 编写。完整工程和访客四文件修复已分别通过 PR #2、PR #3 接入。

第一阶段真实 MySQL 联调已通过，153 个 HTTP 请求全部符合预期，管理员、宿管、学生均完成浏览器验证。第二阶段楼栋与房间验收尚待执行。 [第一阶段正式报告](docs/team/05-阶段验收/第一阶段真实MySQL联调完成报告.md)

| 你要做什么 | 从这里开始 |
| --- | --- |
| 教师了解项目与交付状态 | [文档总览与历史验收](docs/README.md) |
| 成员首次部署、创建演示账号 | [初始化个人库](#1-初始化个人库)、[启动后端和前端](#3-启动后端和前端)、[首次登录与退出](#4-首次登录退出与排查) |
| 成员找负责模块与公共边界 | [成员开发入口](docs/成员开发入口.md) |
| 查数据库表、外键和版本 | [数据库与正式脚本](sql/README.md) |

| 目录 | 内容 |
| --- | --- |
| [backend/](backend/) | Spring Boot 后端、五模块、共享认证、Mapper 和测试 |
| [frontend/](frontend/) | Vue 前端、路由、业务页面及 API 封装 |
| [sql/](sql/) | 正式 DDL 与参考种子数据 |
| [docs/](docs/) | 当前开发规范、设计版本、项目状态和历史文档索引 |
| [tools/verification/](tools/verification/README.md) | 隔离验证工具与历史脱敏摘要 |

## 1. 初始化个人库

在 Workbench 或 MySQL 客户端连接本机 MySQL，用本机管理员执行：

~~~sql
CREATE DATABASE smds_local_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE smds_local_demo;
SELECT DATABASE();
SHOW TABLES;
~~~

确认选中 `smds_local_demo` 且库为空后，执行 [sql/schema.sql](sql/schema.sql) 全文。若从仓库根目录启动 mysql 客户端，也可执行 `SOURCE sql/schema.sql`。首次执行一次即可。检查预期 9 张表、22 个外键：

~~~sql
SELECT COUNT(*) FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE';
SELECT COUNT(*) FROM information_schema.referential_constraints
WHERE constraint_schema = DATABASE();
~~~

创建应用专用账号。将占位符替换为本机自己设定的数据库密码，避免在版本库保存密码。

~~~sql
CREATE USER 'smds_local_app'@'127.0.0.1' IDENTIFIED BY '<本机应用数据库密码>';
GRANT SELECT ON smds_local_demo.sys_user TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT, UPDATE ON smds_local_demo.building TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT, UPDATE ON smds_local_demo.room TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT, UPDATE ON smds_local_demo.accommodation TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT, UPDATE ON smds_local_demo.repair TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT, UPDATE ON smds_local_demo.visitor TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT ON smds_local_demo.accommodation_log TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT ON smds_local_demo.repair_log TO 'smds_local_app'@'127.0.0.1';
GRANT SELECT, INSERT ON smds_local_demo.visitor_log TO 'smds_local_app'@'127.0.0.1';
~~~

[sql/data.sql](sql/data.sql) 是冻结的参考种子，含不可用于登录的演示哈希。按下面步骤创建可用的合成身份。

## 2. 生成 BCrypt 哈希，创建三种演示角色

在仓库根目录的交互式 PowerShell 执行下列命令。脚本从生产 JAR 提取项目依赖，在临时目录调用现有 Spring Security BCrypt。为三个角色分别输入本机测试密码，使用 12 至 64 个 ASCII 字符。输入隐藏，仅打印哈希。请记住角色对应的密码供浏览器登录使用。

~~~powershell
Push-Location ./backend
try {
    mvn.cmd '-DskipTests' package
    if ($LASTEXITCODE -ne 0) { throw '后端构建失败' }
    $smdsJar = (Get-Item -LiteralPath './target/dormitory-management-0.0.1-SNAPSHOT.jar').FullName
} finally {
    Pop-Location
}

$smdsHashDir = Join-Path ([IO.Path]::GetTempPath()) ("smds-hash-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $smdsHashDir | Out-Null
Push-Location $smdsHashDir
try {
    jar -xf "$smdsJar" BOOT-INF/lib
    if ($LASTEXITCODE -ne 0) { throw '应用依赖提取失败' }
    @'
import java.util.Arrays;
import java.nio.CharBuffer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class LocalDemoHash {
    public static void main(String[] args) {
        var console = System.console();
        if (console == null) throw new IllegalStateException("Use an interactive console");
        for (String role : new String[]{"ADMIN", "DORM_MANAGER", "STUDENT"}) {
            char[] password = console.readPassword("%s test password: ", role);
            if (password == null) throw new IllegalStateException("Password required");
            try {
                if (password.length < 12 || password.length > 64) {
                    throw new IllegalArgumentException("Use 12 to 64 ASCII characters");
                }
                for (char ch : password) {
                    if (ch < 32 || ch > 126) throw new IllegalArgumentException("ASCII required");
                }
                var hash = new BCryptPasswordEncoder().encode(CharBuffer.wrap(password));
                System.out.println(role + " " + hash);
            } finally {
                Arrays.fill(password, '\0');
            }
        }
    }
}
'@ | Set-Content -Encoding ASCII ./LocalDemoHash.java
    java -cp 'BOOT-INF/lib/*' ./LocalDemoHash.java
    if ($LASTEXITCODE -ne 0) { throw 'BCrypt 哈希生成失败' }
} finally {
    Pop-Location
}
~~~

在个人库管理员连接中执行，先把三个占位符换成对应的哈希，不要填明文密码。

~~~sql
USE smds_local_demo;
SELECT DATABASE();
INSERT INTO sys_user (username, password_hash, name, identity_no, role, status) VALUES
('local_admin',   '<ADMIN BCrypt 哈希>',        '本地管理员', 'LOCAL-A1', 'ADMIN',        'ACTIVE'),
('local_manager', '<DORM_MANAGER BCrypt 哈希>', '本地宿管',   'LOCAL-M1', 'DORM_MANAGER', 'ACTIVE'),
('local_student', '<STUDENT BCrypt 哈希>',       '本地学生',   'LOCAL-S1', 'STUDENT',      'ACTIVE');
SELECT id, username, identity_no, role, status
FROM sys_user WHERE username IN ('local_admin','local_manager','local_student');
~~~

## 3. 启动后端和前端

第一个终端从仓库根目录执行，按提示输入应用数据库账号的密码。

~~~powershell
Set-Location ./backend
$env:SPRING_PROFILES_ACTIVE = 'db'
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = '3306'
$env:DB_NAME = 'smds_local_demo'
$env:DB_USERNAME = 'smds_local_app'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host '本机应用数据库密码' -AsSecureString)).Password
try {
    mvn.cmd spring-boot:run
} finally {
    Remove-Item Env:DB_PASSWORD -ErrorAction SilentlyContinue
}
~~~

后端默认监听 8080。等待启动后，可在第二个终端运行 `Invoke-RestMethod 'http://127.0.0.1:8080/api/health'` 检查服务。第二个终端保持在仓库根目录并启动前端：

~~~powershell
Set-Location ./frontend
npm.cmd ci
if ($LASTEXITCODE -ne 0) { throw '前端依赖安装失败' }
npm.cmd run dev
~~~

访问 `http://127.0.0.1:5173/login`。若 Vite 使用其他端口，以终端实际地址为准。`/api` 代理转发至 `127.0.0.1:8080`。

## 4. 首次登录、退出与排查

使用 `local_admin` 和第 2 步的管理员密码登录。演示业务前，由管理员创建楼栋和初始房间，用前面查询到的宿管 ID 绑定楼栋，再为学生办理入住。点击右上角“退出登录”，返回登录页后用 `local_manager` 或 `local_student` 及对应密码切换角色。应用以服务端会话验证身份，浏览器自动获取 CSRF 标记。

| 现象 | 检查项 |
| --- | --- |
| 页面无法访问、接口 500 或 503 | 核对 Vite 终端地址、后端 8080 健康接口、启动日志、db profile、DB_NAME 及个人库账号权限。健康接口通过后再用登录确认数据源。 |
| 登录 401 | 核对用户名、角色密码、BCrypt 哈希与 ACTIVE 状态。会话过期时重新登录。 |
| 操作 403 | 核对角色、楼栋或学生范围，以及 CSRF。浏览器使用同一个本机地址访问。 |
| 操作 409 | 重新查询业务记录的当前状态。超时或提交结果不明时，先查询现态，再决定后续操作。 |

## 构建、验收证据及协作

后端进入 `backend`，执行 `mvn.cmd -Pisolated-it "-Dsmds.it.phase=A" "-Dsmds.it.real-authorized=false" clean verify`。前端进入 `frontend`，执行 `npm.cmd ci` 和 `npm.cmd run build`。标准 Maven 验证无需历史台账。专用历史续跑入口仍须由负责人按审批流程运行，并在交互提示中指定独立归档的证据文件绝对路径。程序保留原摘要校验。

真实验收证据位于负责人分发的 **SMDS-完整项目.zip** 内 `SMDS/验收证据/`。需要截图或验收索引时，向负责人领取正式交付包及 SHA256 清单。接口和数据库说明位于 `docs/`。

成员按各自模块白名单提交实际修改。公共文件由负责人统一审核。已有远程分支先核对最新提交与差异，保留成员真实贡献历史。

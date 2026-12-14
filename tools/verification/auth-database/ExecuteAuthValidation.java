import java.io.Console;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.security.MessageDigest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class ExecuteAuthValidation {
    private static final String DB = "smds_test_member5_auth_it";
    private static final String READER = "smds_it_member5_auth";
    private static final String FIXTURE = "smds_it_member5_auth_fixture";
    private static final String APPROVAL = "SMDS-FOUNDATION-AUTH-IT";
    private static final String GUARD = "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='AUTH_IT_TEMPLATE_REQUIRES_APPROVED_PREPARATION';";
    private static final Map<String,String> FILES = Map.of(
            "00-preflight.sql","0DCB2FD40A7CCBA4BE428F1E86415B74116462AA587A7DF8C5E343AE9DFD8E97",
            "01-schema.sql.template","ADB21E48AB33BC8612731C61C16E883A671A39F7E42DBA3A390FCF7116DBE767",
            "02-grants.sql.template","152026DA8A1E084AB284962C71B75A048BC03697D2BD289233A4909CFE792357",
            "03-cleanup.sql.template","36C3A3D4F22276508B5E013BA968AA54C731A90D4F94D358E2654BFE852DBE68",
            "Invoke-AuthenticationValidation.ps1","5E64F4EE0E55B0986FE398DE24904168983EF165822BA938B6A9C269FA75EDF0");
    private static final Set<String> created = new LinkedHashSet<>();
    private static Path evidence;

    public static void main(String[] args) {
        try { execute(args); }
        catch (Exception error) {
            String reason = error instanceof SQLException sql
                    ? "SQLState=" + sql.getSQLState() + " code=" + sql.getErrorCode()
                    : error instanceof Stop ? error.getMessage() : error.getClass().getSimpleName();
            try { log("AUTH_VALIDATION_STOPPED " + reason); } catch (Exception ignored) {
                System.err.println("AUTH_VALIDATION_STOPPED " + reason);
            }
            System.exit(1);
        }
    }

    private static void execute(String[] args) throws Exception {
        require(args.length == 5 && APPROVAL.equals(args[0]), "AUTH_APPROVAL_REQUIRED");
        Path root = Path.of(args[1]).toRealPath();
        Path scripts = root.resolve("tools/verification/auth-database");
        var contents = new HashMap<String,String>();
        for (var entry : FILES.entrySet()) {
            byte[] data = Files.readAllBytes(scripts.resolve(entry.getKey()));
            require(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data))
                    .equalsIgnoreCase(entry.getValue()), "REVIEWED_FILE_HASH_MISMATCH");
            contents.put(entry.getKey(), new String(data, java.nio.charset.StandardCharsets.UTF_8));
        }
        evidence = root.resolve("backend/target/foundation-database-validation/auth-provision-" + UUID.randomUUID());
        Files.createDirectories(evidence);
        log("Evidence: " + evidence.getFileName());
        Console console = System.console();
        require(console != null, "INTERACTIVE_CONSOLE_REQUIRED");
        String admin = console.readLine("MySQL provisioning administrator username: ");
        require(admin != null && admin.matches("[A-Za-z0-9_]{1,32}") && !admin.startsWith("smds_it_"),
                "INVALID_PROVISIONING_USERNAME");
        String adminSecret = secret(console, "Provisioning administrator password: ");
        String reader = secret(console, "New authentication database password (6-128 letters/digits/_/-): ");
        String fixture = secret(console, "New fixture database password (same format, distinct): ");
        String login = secret(console, "One-time synthetic login password (12-64 letters/digits/_/-): ");
        require(reader.matches("[A-Za-z0-9_-]{6,128}") && fixture.matches("[A-Za-z0-9_-]{6,128}")
                && login.matches("[A-Za-z0-9_-]{12,64}") && Set.copyOf(List.of(adminSecret,reader,fixture,login)).size() == 4,
                "INVALID_OR_REUSED_TEST_PASSWORD");

        try (var connection = admin(admin, adminSecret)) {
            preflight(connection, statements(contents.get("00-preflight.sql")));
            try {
                var encoder = new BCryptPasswordEncoder();
                String schema = contents.get("01-schema.sql.template");
                for (String key : List.of("STUDENT","DISABLED","ROLE","DELETE")) {
                    schema = schema.replace("{{HASH_" + key + "}}", encoder.encode(login));
                }
                steps(connection, schema, "schema");
                steps(connection, contents.get("02-grants.sql.template")
                        .replace("{{AUTH_DB_PASSWORD}}",reader).replace("{{FIXTURE_DB_PASSWORD}}",fixture), "grants");
            } catch (Exception error) {
                try { lockCreated(connection); } catch (SQLException recovery) { log("ACCOUNT_LOCK_RECOVERY_INCOMPLETE"); }
                throw error;
            }
        }

        List<String> command = List.of("powershell.exe","-NoProfile","-File",
                scripts.resolve("Invoke-AuthenticationValidation.ps1").toString(),
                "-ApprovalId", APPROVAL,"-JdkHome",args[2],"-MavenHome",args[3],"-MavenRepository",args[4]);
        log("AUTH_TEST_START; re-enter the three test passwords at the prompts");
        int result = new ProcessBuilder(command).directory(root.toFile()).inheritIO().start().waitFor();
        require(result == 0, "AUTH_TEST_FAILED_PRESERVE_FIXTURE_AND_EVIDENCE");

        try (var connection = admin(admin, adminSecret);
             var statement = connection.createStatement()) {
            var cleanup = statements(contents.get("03-cleanup.sql.template"));
            require(created.equals(Set.of(READER,FIXTURE)), "UNCONFIRMED_OBJECT_OWNERSHIP");
            for (int i = 0; i < cleanup.size() - 1; i++) {
                statement.executeUpdate(cleanup.get(i));
                log("cleanup step " + (i+1) + " completed");
            }
            try (var rows = statement.executeQuery(cleanup.get(cleanup.size()-1))) {
                require(rows.next() && rows.getInt(1) == 0, "AUTH_FIXTURE_ROWS_REMAIN");
            }
            try (var rows = statement.executeQuery("SELECT COUNT(*) FROM mysql.user WHERE Host='127.0.0.1'"
                    + " AND User IN ('" + READER + "','" + FIXTURE + "') AND account_locked='Y'")) {
                require(rows.next() && rows.getInt(1) == 2, "AUTH_ACCOUNT_LOCK_VERIFICATION_FAILED");
            }
            log("AUTH_CLEANUP_VERIFIED rows=0 lockedAccounts=2");
        }
    }

    private static Connection admin(String user, String secret) throws SQLException {
        var options = new Properties();
        options.setProperty("user", user);
        options.setProperty("password", secret);
        options.setProperty("sslMode", "REQUIRED");
        options.setProperty("connectTimeout", "5000");
        options.setProperty("socketTimeout", "10000");
        return new com.mysql.cj.jdbc.Driver().connect("jdbc:mysql://127.0.0.1:3306/", options);
    }

    private static void preflight(Connection connection, List<String> sql) throws Exception {
        try (var statement = connection.createStatement()) {
            try (var rows = statement.executeQuery(sql.get(0))) {
                require(rows.next() && "8.0.45".equals(rows.getString(1)) && "".equals(rows.getString(2)),
                        "MYSQL_VERSION_OR_MANDATORY_ROLE_MISMATCH");
            }
            try (var rows = statement.executeQuery(sql.get(1))) {
                require(rows.next() && !rows.getString(2).isBlank(), "TLS_REQUIRED");
            }
            for (int i = 2; i < 4; i++) {
                try (var rows = statement.executeQuery(sql.get(i))) {
                    require(rows.next() && rows.getInt(1) == 0, "AUTH_TARGET_OR_ACCOUNT_ALREADY_EXISTS");
                }
            }
        }
        log("AUTH_PREFLIGHT_OK version=8.0.45 TLS=true targetAbsent=true accountsAbsent=true");
    }

    private static void steps(Connection connection, String template, String stage) throws Exception {
        try (var statement = connection.createStatement()) {
            int index = 0;
            for (String sql : statements(template)) {
                require(!sql.contains("{{"), "UNRENDERED_TEMPLATE");
                statement.executeUpdate(sql);
                if (sql.startsWith("CREATE USER '" + READER + "'")) created.add(READER);
                if (sql.startsWith("CREATE USER '" + FIXTURE + "'")) created.add(FIXTURE);
                log(stage + " step " + ++index + " completed");
            }
        }
    }

    private static void lockCreated(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            for (String user : created) statement.executeUpdate("ALTER USER '" + user + "'@'127.0.0.1' ACCOUNT LOCK");
        }
    }

    private static List<String> statements(String file) {
        String sql = file.replace(GUARD,"").lines().filter(line -> !line.stripLeading().startsWith("--"))
                .collect(java.util.stream.Collectors.joining("\n"));
        return Arrays.stream(sql.split(";")).map(String::strip).filter(part -> !part.isEmpty()).toList();
    }

    private static String secret(Console console, String prompt) throws Stop {
        char[] chars = console.readPassword("%s", prompt);
        require(chars != null && chars.length != 0, "MISSING_LOCAL_PASSWORD");
        try { return new String(chars); } finally { Arrays.fill(chars, '\0'); }
    }

    private static void log(String message) throws Exception {
        System.out.println(message);
        if (evidence != null) Files.writeString(evidence.resolve("operator.log"), message + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static void require(boolean condition, String code) throws Stop {
        if (!condition) throw new Stop(code);
    }

    private static final class Stop extends Exception {
        Stop(String message) { super(message); }
    }
}

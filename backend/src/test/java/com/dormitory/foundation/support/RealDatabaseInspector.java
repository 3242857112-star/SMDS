package com.dormitory.foundation.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Only current-account SELECT metadata; never probes another business database. */
public final class RealDatabaseInspector {
    private RealDatabaseInspector() { }
    public static String grantee(String account) { return "'" + account + "'@'127.0.0.1'"; }
    public record TableGrant(String schema, String table, String privilege, String grantable) { }

    public static void verifySnapshot(String stage, String account, String currentUser, String role,
            List<String> globals, int schemaGrants, int columnGrants, int routineGrants, List<TableGrant> tables) throws SQLException {
        if (!Set.of("B", "C").contains(stage)) { fail("UNKNOWN_PERMISSION_STAGE"); }
        if (!(stage.equals("B") ? IntegrationTargetPolicy.USER_B : IntegrationTargetPolicy.USER_C).equals(account)
                || !currentUser.equals(account + "@127.0.0.1") || !"NONE".equals(role)) { fail("ACCOUNT_OR_ROLE_MISMATCH"); }
        if (globals.stream().anyMatch(p -> !p.equals("USAGE")) || schemaGrants != 0 || columnGrants != 0 || routineGrants != 0) {
            fail("EXCESS_ACCOUNT_PRIVILEGES");
        }
        Set<String> actual = new HashSet<>();
        for (TableGrant grant : tables) {
            if (!grant.schema.equals(IntegrationTargetPolicy.NAME) || !Set.of("foundation_probe", "foundation_audit").contains(grant.table)
                    || !"NO".equals(grant.grantable) || !actual.add(grant.table + ":" + grant.privilege)) {
                fail("UNAPPROVED_TABLE_GRANT");
            }
        }
        Set<String> expected = new HashSet<>();
        for (String table : Set.of("foundation_probe", "foundation_audit")) {
            for (String privilege : stage.equals("B") ? Set.of("SELECT") : Set.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
                expected.add(table + ":" + privilege);
            }
        }
        if (!actual.equals(expected)) { fail("MISSING_OR_EXCESS_TABLE_PRIVILEGES"); }
    }

    public static void verify(Connection connection, IntegrationTargetPolicy.Permit permit) throws SQLException {
        if (permit.database().equals(IntegrationTargetPolicy.MAPPER_DB) || permit.database().equals(IntegrationTargetPolicy.AUTH_DB)) {
            verifyAuth(connection, permit);
            return;
        }
        String currentUser;
        String role;
        try (var statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (ResultSet r = statement.executeQuery(ScopedSql.IDENTITY)) {
                if (!r.next() || r.getInt(1) != 1 || !IntegrationTargetPolicy.NAME.equals(r.getString(2))
                        || !r.getString(4).equals("8.0.45") || !"utf8mb4".equals(r.getString(5))
                        || !"utf8mb4_0900_ai_ci".equals(r.getString(6))) { fail("DATABASE_IDENTITY_MISMATCH"); }
                currentUser = r.getString(3); role = r.getString(7);
            }
        }
        var globals = new java.util.ArrayList<String>();
        var tables = new java.util.ArrayList<TableGrant>();
        String grantee = grantee(permit.account());
        try (PreparedStatement s = own(connection, ScopedSql.GLOBAL, grantee); ResultSet r = s.executeQuery()) {
            while (r.next()) {
                if (!"NO".equals(r.getString(2))) { fail("GLOBAL_GRANT_OPTION_NOT_ADMITTED"); }
                globals.add(r.getString(1));
            }
        }
        try (PreparedStatement s = own(connection, ScopedSql.TABLES, grantee); ResultSet r = s.executeQuery()) {
            while (r.next()) { tables.add(new TableGrant(r.getString(1), r.getString(2), r.getString(3), r.getString(4))); }
        }
        verifySnapshot(permit.candidateStage(), permit.account(), currentUser, role, globals,
                rowCount(connection, ScopedSql.SCHEMA, grantee), rowCount(connection, ScopedSql.COLUMNS, grantee),
                0, tables);
        var grantLines = new java.util.ArrayList<String>();
        try (var statement = connection.createStatement(); var r = statement.executeQuery(ScopedSql.GRANTS)) {
            while (r.next()) { grantLines.add(r.getString(1)); }
        }
        verifyGrantLines(permit.candidateStage(), permit.account(), grantLines);
        try (PreparedStatement s = own(connection, ScopedSql.STRUCTURE, IntegrationTargetPolicy.NAME); ResultSet r = s.executeQuery()) {
            Set<String> seen = new HashSet<>();
            while (r.next()) { if (!"InnoDB".equals(r.getString(2))) { fail("NON_INNODB_FIXTURE"); } seen.add(r.getString(1)); }
            if (!seen.equals(Set.of("foundation_probe", "foundation_audit"))) { fail("UNEXPECTED_TEST_OBJECTS"); }
        }
        CountingDataSource.trace().event("realIdentityAndPrivilegesVerified");
    }
    public static void verifyGrantLines(String stage, String account, List<String> lines) throws SQLException {
        var grants = new java.util.ArrayList<TableGrant>();
        String principal = account + "@127.0.0.1";
        var pattern = java.util.regex.Pattern.compile("GRANT ([A-Z, ]+) ON ([a-z0-9_]+)\\.([a-z0-9_]+) TO "
                + java.util.regex.Pattern.quote(principal));
        for (String raw : lines) {
            String line = raw.replace("`", "").replace("'", "");
            if (line.equals("GRANT USAGE ON *.* TO " + principal)) { continue; }
            var match = pattern.matcher(line);
            if (!match.matches()) { fail("UNAPPROVED_GLOBAL_ROLE_ROUTINE_OR_GRANT_OPTION"); }
            for (String privilege : match.group(1).split(",")) {
                grants.add(new TableGrant(match.group(2), match.group(3), privilege.trim(), "NO"));
            }
        }
        verifySnapshot(stage, account, principal, "NONE", List.of(), 0, 0, 0, grants);
    }
    static void verifyAuthGrants(String stage, String principal, List<String> lines) throws SQLException {
        String table = IntegrationTargetPolicy.AUTH_DB + ".sys_user";
        Set<String> grants = new HashSet<>();
        for (String raw : lines) {
            String line = raw.replace("`", "").replace("'", "");
            if (line.equals("GRANT USAGE ON *.* TO " + principal)) { continue; }
            String suffix = " ON " + table + " TO " + principal;
            if (!line.startsWith("GRANT ") || !line.endsWith(suffix)) { fail("AUTH_EXCESS_GRANT"); }
            for (String grant : line.substring(6, line.length() - suffix.length()).split(",\\s*")) {
                if (!grants.add(grant)) { fail("AUTH_DUPLICATE_GRANT"); }
            }
        }
        Set<String> expected = switch (stage) {
            case "AUTH" -> Set.of("SELECT");
            case "AUTH_FIXTURE" -> Set.of("SELECT (id)", "UPDATE (role)", "DELETE");
            default -> Set.of();
        };
        if (expected.isEmpty() || !grants.equals(expected)) { fail("AUTH_GRANT_MISMATCH"); }
    }

    private static void verifyAuth(Connection connection, IntegrationTargetPolicy.Permit permit) throws SQLException {
        var principal = permit.account() + "@127.0.0.1";
        try (var statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (var r = statement.executeQuery(ScopedSql.IDENTITY)) {
                if (!r.next() || r.getInt(1) != 1 || !permit.database().equals(r.getString(2))
                        || !principal.equals(r.getString(3)) || !"8.0.45".equals(r.getString(4))
                        || !"utf8mb4".equals(r.getString(5)) || !"utf8mb4_0900_ai_ci".equals(r.getString(6))
                        || !"NONE".equals(r.getString(7))) { fail("AUTH_IDENTITY_MISMATCH"); }
            }
            try (var r = statement.executeQuery(ScopedSql.GRANTS)) {
                var lines = new java.util.ArrayList<String>();
                while (r.next()) { lines.add(r.getString(1)); }
                if (permit.database().equals(IntegrationTargetPolicy.MAPPER_DB)) {
                    MapperSqlScope.verifyGrants(permit.candidateStage(), principal, lines);
                } else {
                    verifyAuthGrants(permit.candidateStage(), principal, lines);
                }
            }
            try (var r = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
                if (!r.next() || r.getString(2).isBlank()) { fail("AUTH_TLS_REQUIRED"); }
            }
        }
        CountingDataSource.trace().event("realIdentityAndPrivilegesVerified");
    }

    private static PreparedStatement own(Connection c, String sql, String parameter) throws SQLException {
        PreparedStatement s = c.prepareStatement(sql); s.setQueryTimeout(5); s.setString(1, parameter); return s;
    }
    private static int rowCount(Connection c, String sql, String grantee) throws SQLException {
        int n = 0;
        try (PreparedStatement s = own(c, sql, grantee); ResultSet r = s.executeQuery()) { while (r.next()) { n++; } }
        return n;
    }
    private static void fail(String code) throws SQLException { throw new SQLException(code, "42000"); }
}

package com.dormitory.foundation.support;

import java.sql.SQLException;
import java.util.Map;
import java.util.Set;

/** Exact prepared SQL plans, not a permissive parser or arbitrary SQL execution API. */
public final class ScopedSql {
    public static final String DB = "`smds_test_member5_foundation_it`";
    public static final String PROBE = DB + ".`foundation_probe`";
    public static final String AUDIT = DB + ".`foundation_audit`";
    public static final String IDENTITY = "SELECT 1, DATABASE(), CURRENT_USER(), VERSION(), @@character_set_database, @@collation_database, CURRENT_ROLE()";
    public static final String GLOBAL = "SELECT PRIVILEGE_TYPE, IS_GRANTABLE FROM information_schema.USER_PRIVILEGES WHERE GRANTEE=?";
    public static final String SCHEMA = "SELECT TABLE_SCHEMA, PRIVILEGE_TYPE FROM information_schema.SCHEMA_PRIVILEGES WHERE GRANTEE=?";
    public static final String TABLES = "SELECT TABLE_SCHEMA, TABLE_NAME, PRIVILEGE_TYPE, IS_GRANTABLE FROM information_schema.TABLE_PRIVILEGES WHERE GRANTEE=?";
    public static final String COLUMNS = "SELECT TABLE_SCHEMA, TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMN_PRIVILEGES WHERE GRANTEE=?";
    public static final String GRANTS = "SHOW GRANTS";
    public static final String STRUCTURE = "SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA=? ORDER BY TABLE_NAME";
    public static final String COUNT_PROBE = "SELECT COUNT(*) FROM " + PROBE + " WHERE run_id=?";
    public static final String COUNT_AUDIT = "SELECT COUNT(*) FROM " + AUDIT + " WHERE run_id=?";
    public static final String ROW = "SELECT value_count, version FROM " + PROBE + " WHERE id=? AND run_id=?";
    public static final String LOCK_ROW = ROW + " FOR UPDATE";
    public static final String COUNT_LABEL = "SELECT COUNT(*) FROM " + PROBE + " WHERE run_id=? AND label=?";
    public static final String CONNECTION_ID = "SELECT CONNECTION_ID()";
    public static final String DENIED_CONTROL = "SELECT COUNT(*) FROM " + DB + ".`foundation_denied_control`";
    public static final String INSERT = "INSERT INTO " + PROBE + " (id,run_id,label,value_count,version) VALUES (?,?,?,0,0)";
    public static final String UPDATE = "UPDATE " + PROBE + " SET value_count=value_count+1, version=version+1 WHERE id=? AND run_id=?";
    public static final String INSERT_AUDIT = "INSERT INTO " + AUDIT + " (id,probe_id,run_id,note) VALUES (?,?,?,?)";
    public static final String DELETE_AUDIT = "DELETE FROM " + AUDIT + " WHERE run_id=?";
    public static final String DELETE_PROBE = "DELETE FROM " + PROBE + " WHERE run_id=?";
    public static final String LOCK_TIMEOUT = "SET SESSION innodb_lock_wait_timeout=?";
    public static final String READ_LOCK_TIMEOUT = "SELECT @@session.innodb_lock_wait_timeout";
    private static final Set<String> READ = Set.of(IDENTITY, GLOBAL, SCHEMA, TABLES, COLUMNS, GRANTS, READ_LOCK_TIMEOUT,
            STRUCTURE, COUNT_PROBE, COUNT_AUDIT, ROW, COUNT_LABEL, CONNECTION_ID, DENIED_CONTROL);
    private static final Set<String> WRITE = Set.of(INSERT, UPDATE, INSERT_AUDIT, DELETE_AUDIT, DELETE_PROBE, LOCK_ROW, LOCK_TIMEOUT);
    public static final String AUTH_LOGIN = "SELECT id, role, status, password_hash FROM sys_user WHERE username = ?";
    public static final String AUTH_USER = "SELECT id, role, status FROM sys_user WHERE id = ?";
    public static final String AUTH_ROLE = "UPDATE sys_user SET role = 'ADMIN' WHERE id = 103";
    public static final String AUTH_DELETE = "DELETE FROM sys_user WHERE id = 104";

    private ScopedSql() { }
    public static void check(String sql, String stage) throws SQLException {
        boolean admitted = switch (stage) {
            case "AUTH" -> Set.of(AUTH_LOGIN, AUTH_USER).contains(sql);
            case "MAPPER_READ", "MAPPER_WRITE" -> MapperSqlScope.allows(sql, stage.equals("MAPPER_WRITE"));
            case "AUTH_FIXTURE" -> Set.of(AUTH_ROLE, AUTH_DELETE).contains(sql);
            default -> READ.contains(sql) || (stage.equals("C") && WRITE.contains(sql));
        };
        if (!admitted) {
            CountingDataSource.trace().event("scopedSqlRejected");
            throw new SQLException("SQL_NOT_IN_APPROVED_STAGE_SCOPE", "42000");
        }
    }
    public static void checkParameters(String sql, Map<Integer, Object> p, String runId) throws SQLException {
        int runIndex = switch (sql) {
            case INSERT, UPDATE, ROW, LOCK_ROW -> 2;
            case INSERT_AUDIT -> 3;
            case DELETE_AUDIT, DELETE_PROBE, COUNT_AUDIT, COUNT_PROBE, COUNT_LABEL -> 1;
            default -> 0;
        };
        if (runIndex != 0 && !runId.equals(p.get(runIndex))) {
            throw new SQLException("TEST_RUN_SCOPE_MISMATCH", "42000");
        }
        if (sql.equals(STRUCTURE) && !IntegrationTargetPolicy.NAME.equals(p.get(1))) {
            throw new SQLException("METADATA_SCOPE_MISMATCH", "42000");
        }
        if (sql.equals(LOCK_TIMEOUT) && (!(p.get(1) instanceof Integer n) || n < 1)) {
            throw new SQLException("INVALID_SESSION_TIMEOUT");
        }
    }
}

package com.dormitory.foundation.support;

import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

/** Test-only SQL boundary. Exact statements plus the finite shapes emitted by the approved pager. */
public final class MapperSqlScope {
    public static final String FILTER = "SELECT id FROM repair WHERE student_id = ? AND status = ? ORDER BY id";
    public static final String LOCK_STUDENT = "SELECT role, status FROM sys_user WHERE id = ? FOR SHARE";
    public static final String INSERT = "INSERT INTO mapper_probe (run_id, id, happened_at, image_urls, version) VALUES (?, ?, ?, ?, 0)";
    public static final String SELECT = "SELECT id, happened_at, image_urls, version FROM mapper_probe WHERE run_id = ? AND id = ?";
    public static final String UPDATE = "UPDATE mapper_probe SET version = version + 1 WHERE run_id = ? AND id = ? AND version = ?";
    public static final String DELETE = "DELETE FROM mapper_probe WHERE run_id = ? AND id = ?";
    public static final String COUNT = "SELECT COUNT(*) FROM mapper_probe WHERE run_id = ?";
    private static final Set<String> STUDENT_LOCK_STATEMENTS = Set.of("SELECT GET_LOCK(?, 5)", "SELECT RELEASE_LOCK(?)");
    private static final String FIXTURE_LOCK = "smds:student:" + UUID.nameUUIDFromBytes(
            (IntegrationTargetPolicy.MAPPER_DB + ":101").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final Set<String> RUN_STATEMENTS = Set.of(INSERT, SELECT, UPDATE, DELETE, COUNT);
    private static final String JOIN_SELECT = "SELECTq.idFROM(SELECTr.id,r.created_at,r.student_idASscope_student_id,"
            + "b.manager_idASscope_manager_idFROMrepairrJOINroomrmONrm.id=r.room_idJOINbuildingbONb.id=rm.building_id)qWHERE";
    private static final String FILTERS = "(?:1=1|1=0|q\\.scope_student_id=\\?|q\\.scope_manager_id=\\?)";
    private static final String PAGE = "(?:ORDERBYq\\.created_at(?:ASC|DESC)?,q\\.id(?:ASC|DESC)?)LIMIT\\?(?:,\\?)?";
    private static final String SELECT_PATTERN = Pattern.quote(JOIN_SELECT.toUpperCase(Locale.ROOT)) + FILTERS.toUpperCase(Locale.ROOT);
    private static final Pattern PAGER = Pattern.compile("(?:" + SELECT_PATTERN + PAGE.toUpperCase(Locale.ROOT)
            + "|SELECTCOUNT\\(\\*\\)FROM\\(" + SELECT_PATTERN + "\\)TOTAL)");
    private MapperSqlScope() {}

    static boolean allows(String sql, boolean write) {
        if (write) return RUN_STATEMENTS.contains(sql) || LOCK_STUDENT.equals(sql) || STUDENT_LOCK_STATEMENTS.contains(sql) || ScopedSql.CONNECTION_ID.equals(sql);
        if (FILTER.equals(sql)) return true;
        return PAGER.matcher(sql.replaceAll("\\s+", "").toUpperCase(Locale.ROOT)).matches();
    }

    static void requireRun(String sql, Map<Integer, Object> params, String runId) throws SQLException {
        if (STUDENT_LOCK_STATEMENTS.contains(sql) && !FIXTURE_LOCK.equals(params.get(1))) {
            throw new SQLException("MAPPER_STUDENT_LOCK_SCOPE_MISMATCH", "42000");
        }
        if (LOCK_STUDENT.equals(sql) && !Long.valueOf(101).equals(params.get(1))) {
            throw new SQLException("MAPPER_STUDENT_ID_SCOPE_MISMATCH", "42000");
        }
        if (RUN_STATEMENTS.contains(sql) && !runId.equals(params.get(1))) {
            throw new SQLException("MAPPER_RUN_SCOPE_MISMATCH", "42000");
        }
    }

    static void verifyGrants(String stage, String principal, List<String> lines) throws SQLException {
        Set<String> expected = switch (stage) {
            case "MAPPER_READ" -> Set.of("building:SELECT", "room:SELECT", "repair:SELECT");
            case "MAPPER_WRITE" -> Set.of("mapper_probe:SELECT", "mapper_probe:INSERT", "mapper_probe:UPDATE",
                    "mapper_probe:DELETE", "sys_user:SELECT", "sys_user:UPDATE (status)");
            default -> throw new SQLException("UNAPPROVED_MAPPER_ACCOUNT");
        };
        var actual = new HashSet<String>();
        var pattern = Pattern.compile("GRANT ([A-Za-z(), ]+) ON " + IntegrationTargetPolicy.MAPPER_DB
                + "\\.([a-z_]+) TO " + Pattern.quote(principal));
        for (String raw : lines) {
            String line = raw.replace("`", "").replace("'", "");
            if (line.equals("GRANT USAGE ON *.* TO " + principal)) continue;
            var match = pattern.matcher(line);
            if (!match.matches()) throw new SQLException("MAPPER_GRANT_SCOPE_MISMATCH", "42000");
            for (String grant : match.group(1).split(", *")) {
                if (!actual.add(match.group(2) + ":" + grant)) throw new SQLException("MAPPER_FREE_GRANT_DUPLICATE");
            }
        }
        if (!actual.equals(expected)) throw new SQLException("MAPPER_GRANT_SET_MISMATCH", "42000");
    }
}

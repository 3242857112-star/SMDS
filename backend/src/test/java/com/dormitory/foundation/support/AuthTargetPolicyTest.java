package com.dormitory.foundation.support;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AuthTargetPolicyTest {
    @Test void authScopeRejectsWritesAndFixtureCannotReadCredentials() throws Exception {
        ScopedSql.check(ScopedSql.AUTH_LOGIN, "AUTH");
        ScopedSql.check(ScopedSql.AUTH_USER, "AUTH");
        ScopedSql.check(ScopedSql.AUTH_ROLE, "AUTH_FIXTURE");
        ScopedSql.check(ScopedSql.AUTH_DELETE, "AUTH_FIXTURE");
        assertThrows(SQLException.class, () -> ScopedSql.check(ScopedSql.AUTH_ROLE, "AUTH"));
        assertThrows(SQLException.class, () -> ScopedSql.check(ScopedSql.AUTH_LOGIN, "AUTH_FIXTURE"));
        assertThrows(SQLException.class, () -> ScopedSql.check(ScopedSql.AUTH_LOGIN, "C"));
        assertThrows(SQLException.class, () -> ScopedSql.check(ScopedSql.UPDATE, "AUTH_FIXTURE"));
        assertThrows(SQLException.class, () -> ScopedSql.check("SELECT * FROM dormitory_management.sys_user", "AUTH"));
    }

    @Test void exactGrantsAreRequiredForBothAccounts() throws Exception {
        String table = "`smds_test_member5_auth_it`.`sys_user`";
        String reader = IntegrationTargetPolicy.AUTH_USER + "@127.0.0.1";
        String writer = IntegrationTargetPolicy.AUTH_FIXTURE_USER + "@127.0.0.1";
        String grant = "GRANT SELECT ON " + table + " TO " + reader;
        RealDatabaseInspector.verifyAuthGrants("AUTH", reader, List.of(grant, "GRANT USAGE ON *.* TO " + reader));
        RealDatabaseInspector.verifyAuthGrants("AUTH_FIXTURE", writer,
                List.of("GRANT DELETE, SELECT (id), UPDATE (role) ON " + table + " TO " + writer));
        assertThrows(SQLException.class, () -> RealDatabaseInspector.verifyAuthGrants("AUTH", reader,
                List.of(grant + " WITH GRANT OPTION")));
        assertThrows(SQLException.class, () -> RealDatabaseInspector.verifyAuthGrants("AUTH", reader,
                List.of(grant, "GRANT SELECT ON *.* TO " + reader)));
        assertThrows(SQLException.class, () -> RealDatabaseInspector.verifyAuthGrants("AUTH_FIXTURE", writer,
                List.of("GRANT SELECT, UPDATE, DELETE ON " + table + " TO " + writer)));
    }
}

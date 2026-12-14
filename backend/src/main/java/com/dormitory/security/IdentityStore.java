package com.dormitory.security;

import java.util.Optional;
import com.dormitory.identity.Role;
import com.dormitory.identity.UserStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Repository;

@Repository
class IdentityStore {
    private final ObjectProvider<JdbcOperations> jdbc;

    IdentityStore(ObjectProvider<JdbcOperations> jdbc) {
        this.jdbc = jdbc;
    }

    record LoginIdentity(CurrentUserSnapshot user, String passwordHash) {
        @Override public String toString() { return "LoginIdentity[redacted]"; }
    }

    Optional<LoginIdentity> byUsername(String username) {
        return database().query("SELECT id, role, status, password_hash FROM sys_user WHERE username = ?",
                (rs, index) -> new LoginIdentity(snapshot(rs.getLong("id"), rs.getString("role"),
                        rs.getString("status")), rs.getString("password_hash")), username).stream().findFirst();
    }

    Optional<CurrentUserSnapshot> byId(long id) {
        return database().query("SELECT id, role, status FROM sys_user WHERE id = ?",
                (rs, index) -> snapshot(rs.getLong("id"), rs.getString("role"), rs.getString("status")),
                id).stream().findFirst();
    }

    private JdbcOperations database() {
        var operations = jdbc.getIfAvailable();
        if (operations == null) {
            throw new DataAccessResourceFailureException("Identity database unavailable");
        }
        return operations;
    }

    private static CurrentUserSnapshot snapshot(long id, String role, String status) {
        return new CurrentUserSnapshot(id, Role.valueOf(role), UserStatus.valueOf(status));
    }
}

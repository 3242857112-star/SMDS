package com.dormitory.security;

import com.dormitory.exception.BusinessException;
import com.dormitory.identity.*;
import com.dormitory.security.scope.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;

class DataScopeTest {
    private final CurrentUser user = new CurrentUser();
    private final DataScopeService scopes = new DataScopeService(user);

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void requiresTrustedAuthentication() {
        assertThrows(BusinessException.class, scopes::forCurrentUser);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        new CurrentUserSnapshot(42L, Role.ADMIN, UserStatus.ACTIVE), null));
        assertThrows(BusinessException.class, scopes::forCurrentUser);
    }

    @Test void mapsEachRoleAndRejectsElevatedAction() {
        authenticate(Role.STUDENT);
        assertEquals(new DataScope.Self(42), scopes.forCurrentUser());
        assertThrows(BusinessException.class, () -> user.requireRole(Role.ADMIN));
        authenticate(Role.DORM_MANAGER);
        assertEquals(new DataScope.ManagedBuildings(42), scopes.forCurrentUser());
        authenticate(Role.ADMIN);
        assertEquals(new DataScope.All(), scopes.forCurrentUser());
    }

    private void authenticate(Role role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        new CurrentUserSnapshot(42L, role, UserStatus.ACTIVE), null, java.util.List.of()));
    }
}

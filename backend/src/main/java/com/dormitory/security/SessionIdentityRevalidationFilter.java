package com.dormitory.security;

import java.io.IOException;
import com.dormitory.identity.UserStatus;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

class SessionIdentityRevalidationFilter extends OncePerRequestFilter {
    private final CurrentUser currentUser;
    private final IdentityStore identities;
    private final SecurityResultHandlers errors;

    SessionIdentityRevalidationFilter(CurrentUser currentUser, IdentityStore identities, SecurityResultHandlers errors) {
        this.currentUser = currentUser;
        this.identities = identities;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var sessionUser = currentUser.find().orElse(null);
        // Revoking a local session needs no database access. CSRF and authorization still run.
        if (sessionUser != null && !SecurityConfig.isHealth(request) && !SecurityConfig.isLogout(request)) {
            CurrentUserSnapshot fresh;
            try {
                fresh = identities.byId(sessionUser.id()).orElse(null);
            } catch (RuntimeException unavailable) {
                errors.write(response, 500);
                return;
            }
            if (fresh == null || fresh.status() != UserStatus.ACTIVE || fresh.role() != sessionUser.role()) {
                new SecurityContextLogoutHandler().logout(request, response, null);
                errors.write(response, fresh != null && fresh.status() == UserStatus.DISABLED ? 403 : 401);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}

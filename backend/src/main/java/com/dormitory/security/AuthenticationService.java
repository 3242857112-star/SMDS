package com.dormitory.security;

import java.util.List;
import java.util.Locale;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.UserStatus;
import jakarta.servlet.http.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class AuthenticationService {
    private final AuthenticationManager manager;
    private final SessionAuthenticationStrategy sessions;
    private final SecurityContextRepository contexts;

    AuthenticationService(AuthenticationManager manager, SessionAuthenticationStrategy sessions,
                          SecurityContextRepository contexts) {
        this.manager = manager;
        this.sessions = sessions;
        this.contexts = contexts;
    }

    static AuthenticationManager manager(IdentityStore identities, PasswordEncoder encoder) {
        String dummyHash = encoder.encode(java.util.UUID.randomUUID().toString());
        return input -> {
            String username = input.getName().trim().toLowerCase(Locale.ROOT);
            String password = (String) input.getCredentials();
            var identity = identities.byUsername(username).orElse(null);
            boolean matches = encoder.matches(password, identity == null ? dummyHash : identity.passwordHash());
            if (!matches || identity == null || identity.user().status() != UserStatus.ACTIVE) {
                throw new BadCredentialsException("Invalid credentials");
            }
            var user = identity.user();
            return UsernamePasswordAuthenticationToken.authenticated(user, null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
        };
    }

    CurrentUserSnapshot login(String username, String password, HttpServletRequest request,
                              HttpServletResponse response) {
        try {
            var authenticated = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
            sessions.onAuthentication(authenticated, request, response);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authenticated);
            SecurityContextHolder.setContext(context);
            contexts.saveContext(context, request, response);
            return (CurrentUserSnapshot) authenticated.getPrincipal();
        } catch (AuthenticationException denied) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
    }

    void logout(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response,
                SecurityContextHolder.getContext().getAuthentication());
    }
}


package com.dormitory.security;

import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.*;
import org.springframework.security.web.context.*;
import org.springframework.security.web.csrf.*;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean AuthenticationManager authenticationManager(IdentityStore store, PasswordEncoder encoder) {
        return AuthenticationService.manager(store, encoder);
    }

    @Bean HttpSessionSecurityContextRepository contextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean HttpSessionCsrfTokenRepository csrfRepository() { return new HttpSessionCsrfTokenRepository(); }

    @Bean SessionAuthenticationStrategy loginSessionStrategy(HttpSessionCsrfTokenRepository csrf) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf)));
    }

    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, HttpSessionCsrfTokenRepository csrf,
            HttpSessionSecurityContextRepository contexts, CurrentUser currentUser, IdentityStore store,
            SecurityResultHandlers errors,
            @Qualifier("requestMappingHandlerMapping")
            RequestMappingHandlerMapping mvcMappings) throws Exception {
        http.securityContext(context -> context.securityContextRepository(contexts).requireExplicitSave(true))
            .requestCache(cache -> cache.disable())
            .logout(logout -> logout.disable())
            .csrf(options -> options.csrfTokenRepository(csrf))
            .exceptionHandling(options -> options
                .authenticationEntryPoint((request, response, exception) ->
                    errors.write(response, missingApiRead(request, mvcMappings) ? 404 : 401))
                .accessDeniedHandler((request, response, exception) ->
                    errors.write(response, currentUser.find().isEmpty() && !isLogin(request) ? 401 : 403)))
            .addFilterBefore(new SessionIdentityRevalidationFilter(currentUser, store, errors), CsrfFilter.class)
            .authorizeHttpRequests(routes -> routes
                .requestMatchers(SecurityConfig::isHealth, SecurityConfig::isLogin,
                    request -> matches(request, "GET", "/api/auth/csrf")).permitAll()
                .requestMatchers("/api/buildings", "/api/buildings/**", "/api/rooms", "/api/rooms/**")
                    .hasAnyRole("ADMIN", "DORM_MANAGER")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated());
        return http.build();
    }

    static boolean isHealth(HttpServletRequest request) { return matches(request, "GET", "/api/health"); }
    static boolean isLogout(HttpServletRequest request) { return matches(request, "POST", "/api/auth/logout"); }
    private static boolean isLogin(HttpServletRequest request) { return matches(request, "POST", "/api/auth/login"); }
    private static boolean missingApiRead(HttpServletRequest request, RequestMappingHandlerMapping mappings) {
        if (!"GET".equals(request.getMethod()) || !request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            return false;
        }
        try {
            return mappings.getHandler(request) == null;
        } catch (Exception invalidMapping) {
            return false;
        }
    }
    private static boolean matches(HttpServletRequest request, String method, String path) {
        return method.equals(request.getMethod()) && (request.getContextPath() + path).equals(request.getRequestURI());
    }
}

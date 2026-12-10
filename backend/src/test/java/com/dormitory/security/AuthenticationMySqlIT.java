package com.dormitory.security;

import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import com.dormitory.exception.GlobalExceptionHandler;
import com.dormitory.foundation.support.GuardedIntegrationDataSource;
import com.dormitory.foundation.support.IntegrationTargetPolicy;
import com.dormitory.foundation.support.ScopedSql;
import com.dormitory.identity.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.core.env.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthenticationMySqlIT {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test void realIdentityLifecycle() throws Exception {
        String secret = System.getenv("TEST_AUTH_SYNTHETIC_PASSWORD");
        assertNotNull(secret, "Missing ephemeral synthetic fixture password");
        try (var reader = GuardedIntegrationDataSource.forAuthentication(environment(false));
             var writer = GuardedIntegrationDataSource.forAuthentication(environment(true));
             var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            // Explicit imports: no Boot auto-configuration, second datasource discovery or SQL initializer.
            context.addBeanFactoryPostProcessor(factory -> factory.registerSingleton("guardedIdentityDataSource", reader));
            context.register(HttpHarness.class);
            context.refresh();
            var identities = context.getBean(IdentityStore.class);
            assertEquals(Role.STUDENT, identities.byUsername("auth_student").orElseThrow().user().role());
            assertTrue(identities.byId(101L).isPresent());
            assertTrue(identities.byUsername("auth_missing").isEmpty());
            var mvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilters(context.getBean("springSessionRepositoryFilter", Filter.class),
                            context.getBean("springSecurityFilterChain", Filter.class)).build();

            var anonymous = new Client(mvc);
            anonymous.login("auth_student", secret, false).andExpect(status().isForbidden());
            var known = anonymous.login("auth_student", secret + "x", true).andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString();
            assertEquals(known, anonymous.login("auth_missing", secret, true).andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString());
            assertEquals(known, anonymous.login("auth_disabled", secret, true).andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString());
            var first = new Client(mvc);
            var second = new Client(mvc);
            first.login("auth_student", secret, true).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value("101"));
            second.login("auth_student", secret, true).andExpect(status().isOk());
            first.send(post("/api/auth/logout")).andExpect(status().isForbidden());
            first.send(post("/api/auth/logout").header(first.header, first.csrf())).andExpect(status().isOk());
            first.me(401);
            second.me(200);

            var role = new Client(mvc);
            var deleted = new Client(mvc);
            role.login("auth_role", secret, true).andExpect(status().isOk());
            deleted.login("auth_delete", secret, true).andExpect(status().isOk());
            var fixture = new JdbcTemplate(writer);
            assertEquals(1, fixture.update(ScopedSql.AUTH_ROLE));
            assertEquals(1, fixture.update(ScopedSql.AUTH_DELETE));
            assertEquals(Role.ADMIN, identities.byId(103L).orElseThrow().role());
            assertTrue(identities.byId(104L).isEmpty());
            role.me(401);
            deleted.me(401);
            reader.close();
            second.me(500);
            new Client(mvc).login("auth_student", secret, true).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(500));
        }
    }

    private static ConfigurableEnvironment environment(boolean fixture) {
        var env = new StandardEnvironment();
        env.setActiveProfiles("test-it");
        String password = Objects.requireNonNull(System.getenv(fixture ? "TEST_AUTH_FIXTURE_DB_PASSWORD" : "TEST_AUTH_DB_PASSWORD"),
                "Missing dedicated database credential");
        env.getPropertySources().addFirst(new MapPropertySource("auth-test-target", Map.ofEntries(
                Map.entry("TEST_DB_HOST", IntegrationTargetPolicy.HOST), Map.entry("TEST_DB_PORT", IntegrationTargetPolicy.PORT),
                Map.entry("TEST_DB_NAME", IntegrationTargetPolicy.AUTH_DB), Map.entry("TEST_DB_PASSWORD", password),
                Map.entry("TEST_DB_USERNAME", fixture ? IntegrationTargetPolicy.AUTH_FIXTURE_USER : IntegrationTargetPolicy.AUTH_USER),
                Map.entry("smds.it.account-stage", fixture ? "AUTH_FIXTURE" : "AUTH"),
                Map.entry("smds.it.jdbc-url", "jdbc:mysql://127.0.0.1:3306/" + IntegrationTargetPolicy.AUTH_DB),
                Map.entry("spring.sql.init.mode", "never"), Map.entry("spring.flyway.enabled", "false"),
                Map.entry("spring.liquibase.enabled", "false"), Map.entry("spring.autoconfigure.exclude",
                   "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration,com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration"))));
        return env;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({SecurityConfig.class, SessionConfig.class, AuthController.class, AuthenticationService.class,
            IdentityStore.class, CurrentUser.class, SecurityResultHandlers.class, GlobalExceptionHandler.class})
    static class HttpHarness {
        @Bean ObjectMapper objectMapper() { return JSON; }
        @Bean JdbcTemplate jdbcTemplate(DataSource source) { return new JdbcTemplate(source); }
    }

    private static final class Client {
        final MockMvc mvc;
        Cookie cookie;
        String header;
        Client(MockMvc mvc) { this.mvc = mvc; }

        ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
            if (cookie != null) request.cookie(cookie);
            var result = mvc.perform(request);
            var updated = result.andReturn().getResponse().getCookie("JSESSIONID");
            if (updated != null) cookie = updated.getMaxAge() == 0 ? null : updated;
            return result;
        }

        String csrf() throws Exception {
            var response = send(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn().getResponse();
            var token = JSON.readTree(response.getContentAsString()).path("data");
            header = token.path("headerName").asText();
            return token.path("token").asText();
        }

        ResultActions login(String user, String password, boolean includeCsrf) throws Exception {
            var request = post("/api/auth/login").contentType("application/json")
                    .content(JSON.writeValueAsString(Map.of("username", user, "password", password)));
            if (includeCsrf) { String token = csrf(); request.header(header, token); }
            return send(request);
        }

        void me(int expected) throws Exception {
            send(get("/api/auth/me")).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(expected));
        }
    }
}

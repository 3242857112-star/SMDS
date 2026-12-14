package com.dormitory.security;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Optional;
import com.dormitory.identity.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.MapSessionRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {com.dormitory.DormitoryApplication.class, SecurityContractTest.Probe.class})
class SecurityContractTest {
    private static final String PASSWORD = "Synthetic test password";
    private static final long ID = 9007199254740993L;
    private static final CurrentUserSnapshot STUDENT = new CurrentUserSnapshot(ID, Role.STUDENT, UserStatus.ACTIVE);
    private static final CurrentUserSnapshot ADMIN = new CurrentUserSnapshot(ID, Role.ADMIN, UserStatus.ACTIVE);
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder encoder;
    @Autowired MapSessionRepository sessions;
    @MockitoBean IdentityStore identities;
    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach void account() { account(STUDENT); }
    private void account(CurrentUserSnapshot user) {
        when(identities.byUsername("fixture")).thenReturn(Optional.of(new IdentityStore.LoginIdentity(user, encoder.encode(PASSWORD))));
        when(identities.byId(ID)).thenReturn(Optional.of(user));
    }

    @Test void loginRotatesSessionAndCsrfAndLogoutInvalidatesBoth() throws Exception {
        var browser = new Browser();
        String preLogin = browser.csrf();
        String original = browser.cookie;
        var login = browser.login(preLogin, PASSWORD);
        assertEquals(200, login.statusCode());
        assertEquals(Long.toString(ID), data(login).get("id").textValue());
        assertNotEquals(original, browser.cookie);
        assertTrue(login.headers().firstValue("Set-Cookie").orElseThrow().contains("HttpOnly"));
        assertTrue(login.headers().firstValue("Set-Cookie").orElseThrow().contains("SameSite=Lax"));
        var old = new Browser();
        old.cookie = original;
        assertStatus(401, old.get("/api/auth/me"));
        assertStatus(403, browser.post("/api/auth/logout", preLogin, "{}"));
        String fresh = browser.csrf();
        String authenticated = browser.cookie;
        assertStatus(200, browser.post("/api/auth/logout", fresh, "{}"));
        browser.cookie = authenticated;
        assertStatus(401, browser.get("/api/auth/me"));
    }

    @Test void rejectsWrongMissingAndDisabledAccountsWithoutEnumeration() throws Exception {
        var browser = new Browser();
        String token = browser.csrf();
        var wrong = browser.login(token, "wrong");
        assertStatus(401, wrong);
        when(identities.byUsername("fixture")).thenReturn(Optional.empty());
        assertEquals(wrong.body(), browser.login(token, PASSWORD).body());
        account(new CurrentUserSnapshot(ID, Role.STUDENT, UserStatus.DISABLED));
        assertEquals(wrong.body(), browser.login(token, PASSWORD).body());
        assertStatus(401, browser.get("/api/auth/me"));
    }

    @Test void requestValidationAndCsrfPrecedence() throws Exception {
        var browser = new Browser();
        assertStatus(401, browser.post("/api/auth/logout", null, "{}"));
        assertStatus(401, browser.get("/api/auth/me"));
        assertStatus(403, browser.login(null, PASSWORD));
        String token = browser.csrf();
        assertStatus(403, browser.login("invalid", PASSWORD));
        assertStatus(400, browser.post("/api/auth/login", token, "{}"));
        assertStatus(400, browser.post("/api/auth/login", token, "{"));
        assertStatus(400, browser.post("/api/auth/login", token,
                json.writeValueAsString(java.util.Map.of("username", "fixture", "password", "密".repeat(25)))));
    }

    @Test void privilegesComeFromDatabaseAndChangesInvalidateExistingSession() throws Exception {
        var browser = authenticated();
        assertStatus(403, browser.get("/api/admin/probe?role=ADMIN&userId=1"));
        account(ADMIN);
        assertStatus(401, browser.get("/api/auth/me"));
        var admin = authenticated();
        assertStatus(200, admin.get("/api/admin/probe"));
        when(identities.byId(ID)).thenReturn(Optional.of(new CurrentUserSnapshot(ID, Role.ADMIN, UserStatus.DISABLED)));
        assertStatus(403, admin.get("/api/auth/me"));
        assertStatus(401, admin.get("/api/auth/me"));
    }

    @Test void identityStoreFailureIs500AndMissingUserInvalidates() throws Exception {
        var browser = authenticated();
        when(identities.byId(ID)).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("fixture"));
        assertStatus(500, browser.get("/api/auth/me"));
        doReturn(Optional.empty()).when(identities).byId(ID);
        assertStatus(401, browser.get("/api/auth/me"));
        assertStatus(401, browser.get("/api/auth/me"));
    }

    @Test void logoutDuringIdentityStoreFailureRequiresCsrfAndRevokesTheSession() throws Exception {
        var browser = authenticated();
        String token = browser.csrf();
        String oldCookie = browser.cookie;
        when(identities.byId(ID)).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("fixture"));

        assertStatus(500, browser.get("/api/auth/me"));
        assertStatus(403, browser.post("/api/auth/logout", null, "{}"));
        assertStatus(403, browser.post("/api/auth/logout", "invalid", "{}"));
        assertStatus(200, browser.post("/api/auth/logout", token, "{}"));

        browser.cookie = oldCookie;
        assertStatus(401, browser.get("/api/auth/me"));
        assertStatus(401, browser.post("/api/auth/logout", token, "{}"));
    }

    @Test void concurrentSessionsAreIndependentAndExpiredSessionIsRejected() throws Exception {
        var first = new Browser();
        var second = new Browser();
        var one = java.util.concurrent.CompletableFuture.runAsync(() -> loginUnchecked(first));
        var two = java.util.concurrent.CompletableFuture.runAsync(() -> loginUnchecked(second));
        java.util.concurrent.CompletableFuture.allOf(one, two).get(15, java.util.concurrent.TimeUnit.SECONDS);
        assertNotEquals(first.cookie, second.cookie);
        var session = sessions.findById(new String(java.util.Base64.getDecoder().decode(first.cookie.split("=", 2)[1]),
                java.nio.charset.StandardCharsets.UTF_8));
        assertNotNull(session);
        session.setMaxInactiveInterval(Duration.ofMillis(1));
        sessions.save(session);
        Thread.sleep(15);
        assertStatus(401, first.get("/api/auth/me"));
        assertStatus(200, second.get("/api/auth/me"));
    }

    private void loginUnchecked(Browser browser) {
        try { assertStatus(200, browser.login(browser.csrf(), PASSWORD)); }
        catch (Exception failure) { throw new IllegalStateException(failure); }
    }

    private Browser authenticated() throws Exception {
        var browser = new Browser();
        assertStatus(200, browser.login(browser.csrf(), PASSWORD));
        return browser;
    }

    private JsonNode data(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body()).get("data");
    }

    private void assertStatus(int status, HttpResponse<String> response) throws Exception {
        assertEquals(status, response.statusCode());
        assertEquals(status, json.readTree(response.body()).get("code").intValue());
    }

    private final class Browser {
        String cookie;
        String header;
        HttpResponse<String> get(String path) throws Exception { return request(path, null, null); }
        HttpResponse<String> post(String path, String token, String body) throws Exception { return request(path, token, body); }
        String csrf() throws Exception {
            var response = get("/api/auth/csrf");
            assertStatus(200, response);
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
            var payload = data(response);
            header = payload.get("headerName").textValue();
            return payload.get("token").textValue();
        }
        HttpResponse<String> login(String token, String password) throws Exception {
            return post("/api/auth/login", token,
                    json.writeValueAsString(java.util.Map.of("username", " Fixture ", "password", password, "role", "ADMIN")));
        }
        private HttpResponse<String> request(String path, String token, String body) throws Exception {
            var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
            req.header("X-User-Id", "1").header("X-Role", "ADMIN");
            if (cookie != null) req.header("Cookie", cookie);
            if (token != null) req.header(header, token);
            if (body != null) req.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
            var response = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            response.headers().allValues("Set-Cookie").stream().filter(value -> value.startsWith("JSESSIONID="))
                    .reduce((one, two) -> two).ifPresent(value -> cookie = value.split(";", 2)[0]);
            return response;
        }
    }

    @RestController
    static class Probe {
        @GetMapping("/api/admin/probe")
        com.dormitory.response.Result<Void> admin() { return com.dormitory.response.Result.success(null); }
    }
}

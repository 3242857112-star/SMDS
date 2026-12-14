package com.dormitory.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.web.http.CookieSerializer.CookieValue;
import static org.junit.jupiter.api.Assertions.*;

class SessionRepositoryTest {
    @Test void staleWritesCannotRestoreDeletedOrRotatedSessions() {
        var repository = new SessionConfig().sessionRepository();
        var original = repository.createSession();
        String oldId = original.getId();
        var concurrent = repository.findById(oldId);
        String newId = original.changeSessionId();
        repository.save(original);
        repository.save(concurrent);
        assertNull(repository.findById(oldId));
        var stale = repository.findById(newId);
        assertNotNull(stale);
        repository.deleteById(newId);
        repository.save(stale);
        assertNull(repository.findById(newId));
    }

    @Test void productionCookieRequiresHttps() {
        var serializer = new SessionConfig().cookieSerializer(new MockEnvironment().withProperty("spring.profiles.active", "prod"));
        var response = new MockHttpServletResponse();
        serializer.writeCookieValue(new CookieValue(new MockHttpServletRequest(), response, "synthetic"));
        var cookie = response.getCookie("JSESSIONID");
        assertNotNull(cookie);
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.getSecure());
        assertEquals("Lax", cookie.getAttribute("SameSite"));
    }
}

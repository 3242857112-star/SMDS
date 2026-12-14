package com.dormitory.security;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.*;
import org.springframework.session.*;
import org.springframework.session.config.annotation.web.http.EnableSpringHttpSession;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableSpringHttpSession
@EnableScheduling
class SessionConfig {
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    @Bean MapSessionRepository sessionRepository() {
        var repository = new MapSessionRepository(sessions) {
            @Override
            public synchronized MapSession createSession() {
                var session = super.createSession();
                super.save(session);
                return session;
            }

            @Override
            public synchronized void save(MapSession session) {
                if (super.findById(session.getOriginalId()) != null || super.findById(session.getId()) != null) {
                    super.save(session);
                }
            }

            @Override
            public synchronized MapSession findById(String id) {
                return super.findById(id);
            }

            @Override
            public synchronized void deleteById(String id) {
                super.deleteById(id);
            }
        };
        repository.setDefaultMaxInactiveInterval(Duration.ofMinutes(30));
        return repository;
    }

    @Scheduled(fixedDelay = 60_000)
    void removeExpiredSessions() {
        sessions.forEach((id, session) -> {
            if (session.isExpired()) {
                sessions.remove(id, session);
            }
        });
    }

    @Bean DefaultCookieSerializer cookieSerializer(Environment environment) {
        var cookie = new DefaultCookieSerializer();
        cookie.setCookieName("JSESSIONID");
        cookie.setCookiePath("/");
        cookie.setUseHttpOnlyCookie(true);
        cookie.setSameSite("Lax");
        cookie.setUseSecureCookie(environment.acceptsProfiles(Profiles.of("prod")));
        return cookie;
    }
}

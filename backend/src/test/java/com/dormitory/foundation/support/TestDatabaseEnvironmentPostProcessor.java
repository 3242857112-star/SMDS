package com.dormitory.foundation.support;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;

/** Auxiliary quarantine; final validation belongs to the guarded refresh/factory path. */
public final class TestDatabaseEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    @Override public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
    @Override public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        CountingDataSource.trace().event("environmentPrepared");
        TestDatabaseGuard.auditPropertySources(environment);
        TestDatabaseGuard.auditStartupProperties(environment);
        // Candidate profile never gains admission through ordinary Boot startup.
        if (Arrays.asList(environment.getActiveProfiles()).contains("test-it") && !IsolatedTestBootstrap.integrationAdmitted()) {
            TestDatabaseGuard.reject("UNCONTROLLED_INTEGRATION_MODE");
        }
        if (requiresAdmission(environment) && !IsolatedTestBootstrap.admitted() && !IsolatedTestBootstrap.courseAdmitted(application, environment)) {
            CountingDataSource.trace().event("guardEntered");
            TestDatabaseGuard.reject("UNCONTROLLED_BOOT_DATABASE_MODE");
        }
    }

    static boolean requiresAdmission(ConfigurableEnvironment environment) {
        TestDatabaseGuard.auditPropertySources(environment);
        TestDatabaseGuard.auditStartupProperties(environment);
        if (java.util.stream.Stream.of("spring.datasource.url", "spring.datasource.jdbc-url",
                "spring.datasource.hikari.jdbc-url", "spring.datasource.jndi-name", "spring.datasource.type")
                .anyMatch(environment::containsProperty)) { return true; }
        String[] profiles = environment.getActiveProfiles().length == 0
                ? environment.getDefaultProfiles() : environment.getActiveProfiles();
        if (Arrays.stream(profiles).anyMatch(p -> !"dev".equals(p))) { return true; }
        // Unknown profiles and datasource aliases must not evade a lowercase profile deny-list.
        for (var source : environment.getPropertySources()) {
            if (source instanceof EnumerablePropertySource<?> enumerable) {
                for (String key : enumerable.getPropertyNames()) {
                    if (key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(java.util.Locale.ROOT)
                            .startsWith("springdatasource")) { return true; }
                }
            }
        }
        return false;
    }
}

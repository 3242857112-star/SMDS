package com.dormitory.foundation.support;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.CompositePropertySource;

/** Pure validation. No DataSource/driver is constructed or loaded by this class. */
public final class TestDatabaseGuard {
    static CourseTarget.Permit course(String approval,String url,boolean admin,Set<String> keys) {
        return CourseTarget.issue(approval,url,admin,keys);
    }
    public static final String HOST = "smds.invalid";
    public static final String PORT = "13306";
    public static final String NAME = "smds_test_member5_foundation";
    public static final String USER = "fictional_fixture";
    // Synthetic test-only value, never used for authentication or network connections.
    public static final String SYNTHETIC_SECRET = "synthetic-no-network-only";
    public static final String URL = "jdbc:mysql://" + HOST + ":" + PORT + "/" + NAME;
    public static final Set<String> EXCLUSIONS = Set.of(
            "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
            "org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration",
            "com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration");
    private static final Pattern NAME_PATTERN = Pattern.compile("smds_test_[a-z][a-z0-9]{0,15}_[a-z][a-z0-9_]{0,31}");
    private static final Pattern URL_PATTERN = Pattern.compile("jdbc:mysql://([a-z0-9.-]+):([0-9]{1,5})/([a-z0-9_]+)");
    private static final Set<String> SOURCE_KEYS = Set.of("url", "username", "password", "type",
            "hikarijdbcurl", "hikariusername", "hikaripassword", "hikariminimumidle", "hikarimaximumpoolsize",
            "hikariconnectiontimeout", "hikarivalidationtimeout", "hikariinitializationfailtimeout");
    private static final Set<String> ENUMERABLE_SOURCES = Set.of(
            "org.springframework.core.env.MapPropertySource", "org.springframework.core.env.PropertiesPropertySource",
            "org.springframework.core.env.SystemEnvironmentPropertySource", "org.springframework.core.env.CompositePropertySource",
            "org.springframework.core.io.support.ResourcePropertySource", "org.springframework.mock.env.MockPropertySource",
            "org.springframework.boot.env.OriginTrackedMapPropertySource",
            "org.springframework.boot.ApplicationInfoPropertySource",
            "org.springframework.core.env.SimpleCommandLinePropertySource",
            "org.springframework.boot.test.autoconfigure.properties.AnnotationsPropertySource",
            "org.springframework.boot.env.SystemEnvironmentPropertySourceEnvironmentPostProcessor$OriginAwareSystemEnvironmentPropertySource",
            "org.springframework.test.context.support.DynamicValuesPropertySource",
            "org.springframework.web.context.support.ServletContextPropertySource",
            "org.springframework.web.context.support.ServletConfigPropertySource");
    private static final Set<String> OPAQUE_FRAMEWORK_SOURCES = Set.of(
            "org.springframework.boot.context.properties.source.ConfigurationPropertySourcesPropertySource",
            "org.springframework.boot.env.RandomValuePropertySource",
            "org.springframework.core.env.PropertySource$StubPropertySource");
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "spring.datasource.url", "spring.datasource.jdbc-url", "spring.datasource.hikari.jdbc-url",
            "spring.datasource.username", "spring.datasource.password", "spring.datasource.type",
            "spring.datasource.jndi-name", "spring.datasource.driver-class-name",
            "spring.datasource.hikari.username", "spring.datasource.hikari.password",
            "spring.datasource.hikari.data-source-class-name", "spring.datasource.hikari.data-source-properties",
            "spring.datasource.hikari.connection-init-sql", "spring.datasource.hikari.schema", "spring.datasource.hikari.catalog",
            "spring.sql.init.mode", "spring.sql.init.schema-locations", "spring.sql.init.data-locations",
            "spring.autoconfigure.exclude", "TEST_DB_HOST", "TEST_DB_PORT", "TEST_DB_NAME",
            "TEST_DB_USERNAME", "TEST_DB_PASSWORD", "context.initializer.classes", "spring.main.initializers",
            "spring.main.sources");
    private static final Set<String> FORBIDDEN_FINAL_KEYS = Set.of(
            "spring.datasource.jdbc-url", "spring.datasource.jndi-name", "spring.datasource.driver-class-name",
            "spring.datasource.hikari.data-source-class-name", "spring.datasource.hikari.data-source-properties",
            "spring.datasource.hikari.connection-init-sql", "spring.datasource.hikari.schema", "spring.datasource.hikari.catalog",
            "spring.sql.init.schema-locations", "spring.sql.init.data-locations");

    private TestDatabaseGuard() { }

    /** Batch 1A permits only this fixed fictional target; env values cannot approve a real target. */
    public static ApprovedTarget validate(ConfigurableEnvironment env) {
        CountingDataSource.trace().event("guardEntered");
        try {
            inspectPropertySources(env);
            if (!Set.of(env.getActiveProfiles()).equals(Set.of("test"))) { reject("PROFILE_NOT_ISOLATED"); }
            auditStartupProperties(env);
            for (String key : FORBIDDEN_FINAL_KEYS) {
                if (env.getProperty(key) != null || bound(env, key) != null) { reject("UNAPPROVED_DATASOURCE_PROPERTY"); }
            }
            String host = required(env, "TEST_DB_HOST");
            String port = required(env, "TEST_DB_PORT");
            String name = required(env, "TEST_DB_NAME");
            String user = required(env, "TEST_DB_USERNAME");
            String secret = required(env, "TEST_DB_PASSWORD");
            if (name.equalsIgnoreCase("dormitory_management")) { reject("FORMAL_DATABASE"); }
            if (!NAME_PATTERN.matcher(name).matches()) { reject("DATABASE_PREFIX"); }
            if (!HOST.equals(host) || !PORT.equals(port) || !NAME.equals(name)) { reject("UNAPPROVED_TARGET"); }
            if (!USER.equals(user) || !SYNTHETIC_SECRET.equals(secret)) { reject("UNAPPROVED_SYNTHETIC_SOURCE"); }
            String url = bound(env, "spring.datasource.url");
            checkUrl(url, host, port, name);
            String hikariUrl = bound(env, "spring.datasource.hikari.jdbc-url");
            if (hikariUrl != null) { checkUrl(hikariUrl, host, port, name); }
            requireEqual(user, bound(env, "spring.datasource.username"), "USERNAME_SOURCE");
            requireEqual(secret, bound(env, "spring.datasource.password"), "PASSWORD_SOURCE");
            String hu = bound(env, "spring.datasource.hikari.username");
            String hp = bound(env, "spring.datasource.hikari.password");
            if (hu != null) { requireEqual(user, hu, "HIKARI_USERNAME_SOURCE"); }
            if (hp != null) { requireEqual(secret, hp, "HIKARI_PASSWORD_SOURCE"); }
            String type = bound(env, "spring.datasource.type");
            if (type != null && !CountingDataSource.class.getName().equals(type)) { reject("DATASOURCE_TYPE"); }
            if (!"never".equals(bound(env, "spring.sql.init.mode"))) { reject("SQL_INITIALIZATION"); }
            for (String key : Set.of("spring.jpa.hibernate.ddl-auto", "spring.flyway.enabled", "spring.liquibase.enabled")) {
                String value = bound(env, key);
                if (value != null && !Set.of("none", "false").contains(value)) { reject("AUTOMATIC_DDL"); }
            }
            Set<String> excluded = new HashSet<>(Arrays.asList(
                    env.getProperty("spring.autoconfigure.exclude", "").split("\\s*,\\s*")));
            // Boot's Binder also handles YAML lists and indexed property sources.
            excluded.addAll(Binder.get(env).bind("spring.autoconfigure.exclude",
                    org.springframework.boot.context.properties.bind.Bindable.listOf(String.class)).orElseGet(java.util.List::of));
            if (!excluded.containsAll(EXCLUSIONS)) { reject("AUTO_CONFIGURATION_NOT_QUARANTINED"); }
            return new ApprovedTarget(host, port, name, user, secret, url);
        } catch (Rejected ex) {
            throw ex;
        } catch (RuntimeException ex) {
            reject("UNRESOLVED_OR_UNBINDABLE_CONFIGURATION");
            throw new AssertionError("unreachable");
        }
    }

    public static void auditPropertySources(ConfigurableEnvironment env) {
        inspectPropertySources(env);
    }

    /** Pure candidate validation, never a connection authorization. Original validate(env) is unchanged. */
    public static IntegrationTargetPolicy.Permit validateIntegrationCandidate(ConfigurableEnvironment env) {
        return validateIntegrationPolicy(env, false);
    }

    private static IntegrationTargetPolicy.Permit validateIntegrationPolicy(ConfigurableEnvironment env, boolean real) {
        CountingDataSource.trace().event("guardEntered");
        try {
            auditPropertySources(env);
            auditStartupProperties(env);
            if (!Set.of(env.getActiveProfiles()).equals(Set.of("test-it"))) { reject("INTEGRATION_PROFILE_NOT_ISOLATED"); }
            // Unlike the synthetic fixture, candidate mode permits no external datasource binding at all.
            for (String key : SENSITIVE_KEYS) {
                if (key.startsWith("spring.datasource.") && (env.getProperty(key) != null || bound(env, key) != null)) {
                    reject("INTEGRATION_DATASOURCE_OVERRIDE");
                }
            }
            for (var source : env.getPropertySources()) { rejectCandidateDatasourceKeys(source); }
            if (!"never".equals(bound(env, "spring.sql.init.mode"))) { reject("SQL_INITIALIZATION"); }
            for (String key : Set.of("spring.flyway.enabled", "spring.liquibase.enabled")) {
                if (!"false".equals(bound(env, key))) { reject("AUTOMATIC_DDL"); }
            }
            String ddl = bound(env, "spring.jpa.hibernate.ddl-auto");
            if (ddl != null && !"none".equals(ddl)) { reject("AUTOMATIC_DDL"); }
            Set<String> excluded = new HashSet<>(Arrays.asList(env.getProperty("spring.autoconfigure.exclude", "").split("\\s*,\\s*")));
            excluded.addAll(Binder.get(env).bind("spring.autoconfigure.exclude",
                    org.springframework.boot.context.properties.bind.Bindable.listOf(String.class)).orElseGet(java.util.List::of));
            if (!excluded.containsAll(EXCLUSIONS)) { reject("AUTO_CONFIGURATION_NOT_QUARANTINED"); }
            return real ? IntegrationTargetPolicy.validateReal(env) : IntegrationTargetPolicy.validateCandidate(env);
        } catch (Rejected ex) { throw ex; }
        catch (RuntimeException ex) {
            reject("UNRESOLVED_OR_UNBINDABLE_CONFIGURATION");
            throw new AssertionError("unreachable");
        }
    }

    private static void rejectCandidateDatasourceKeys(PropertySource<?> source) {
        if (source instanceof CompositePropertySource composite) {
            for (var child : composite.getPropertySources()) { rejectCandidateDatasourceKeys(child); }
        }
        if (source instanceof EnumerablePropertySource<?> enumerable) {
            for (String key : enumerable.getPropertyNames()) {
                if (key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(java.util.Locale.ROOT).startsWith("springdatasource")) {
                    reject("INTEGRATION_DATASOURCE_OVERRIDE");
                }
            }
        }
    }

    public static void requireIntegrationExecution(ConfigurableEnvironment env) {
        CountingDataSource.trace().event("guardEntered");
        String phase = System.getProperty("smds.it.phase");
        if (("B".equals(phase) || "C".equals(phase) || "AUTH".equals(phase) || "MAPPER".equals(phase)) && !RealDatabaseAuthorization.approved(env)) {
            // Preserve the original A-stage no-approval rejection contract.
            reject("REAL_CONNECTION_NOT_IMPLEMENTED");
        }
        if (!"true".equals(System.getProperty("smds.it.enabled")) || !Set.of("A", "B", "C", "AUTH", "MAPPER").contains(phase == null ? "" : phase)) {
            reject("INTEGRATION_EXECUTION_NOT_ADMITTED");
        }
        auditPropertySources(env);
        auditStartupProperties(env);
        if (!phase.equals(env.getProperty("smds.it.phase")) || !"true".equals(env.getProperty("smds.it.enabled"))) {
            reject("INTEGRATION_EXECUTION_OVERRIDE");
        }
    }

    public static IntegrationTargetPolicy.Permit validateIntegration(ConfigurableEnvironment env) {
        requireIntegrationExecution(env);
        return validateIntegrationPolicy(env, !"A".equals(System.getProperty("smds.it.phase")));
    }

    public static void auditStartupProperties(ConfigurableEnvironment env) {
        for (String key : Set.of("context.initializer.classes", "spring.main.initializers")) {
            String value = env.getProperty(key);
            if (value != null && !value.isBlank()) { reject("INITIALIZER_PROPERTY_NOT_ADMITTED"); }
        }
        String sources = env.getProperty("spring.main.sources");
        if (sources != null && !sources.isBlank()) { reject("APPLICATION_SOURCE_PROPERTY_NOT_ADMITTED"); }
    }

    private static void inspectPropertySources(ConfigurableEnvironment env) {
        // Admit the entire source graph before any aggregate source can invoke a child getter.
        Set<PropertySource<?>> admitted = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (PropertySource<?> source : env.getPropertySources()) { admitSourceGraph(source, admitted); }
        Set<PropertySource<?>> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int index = 0;
        for (PropertySource<?> source : env.getPropertySources()) { auditSource(source, index++, seen, Set.of(env.getActiveProfiles()).equals(Set.of("test"))); }
    }

    private static void admitSourceGraph(PropertySource<?> source, Set<PropertySource<?>> seen) {
        if (!seen.add(source)) { return; }
        boolean enumerable = source instanceof EnumerablePropertySource<?>;
        if (!(enumerable ? ENUMERABLE_SOURCES : OPAQUE_FRAMEWORK_SOURCES).contains(source.getClass().getName())) {
            reject(enumerable ? "UNAPPROVED_ENUMERABLE_SOURCE" : "UNAPPROVED_NON_ENUMERABLE_SOURCE");
        }
        if (source instanceof CompositePropertySource composite) {
            for (var child : composite.getPropertySources()) { admitSourceGraph(child, seen); }
        }
    }

    private static void auditSource(PropertySource<?> source, int index, Set<PropertySource<?>> seen, boolean isolated) {
        if (!seen.add(source)) { return; }
        String type = source.getClass().getName();
        CountingDataSource.trace().event("propertySource[" + index + "]:" + type);
        boolean enumerableSource = source instanceof EnumerablePropertySource<?>;
        if (!(enumerableSource ? ENUMERABLE_SOURCES : OPAQUE_FRAMEWORK_SOURCES).contains(type)) {
            System.out.println("PROPERTY_SOURCE_DENIED type=" + type + " priorityIndex=" + index);
            reject(enumerableSource ? "UNAPPROVED_ENUMERABLE_SOURCE" : "UNAPPROVED_NON_ENUMERABLE_SOURCE");
        }
        if (source instanceof CompositePropertySource composite) {
            int child = 0;
            for (PropertySource<?> nested : composite.getPropertySources()) { auditSource(nested, child++, seen, isolated); }
        }
        // Probe approved sources directly too; aggregate sources need not expose key names.
        for (String key : SENSITIVE_KEYS) {
            Object raw = source.getProperty(key);
            if (raw != null) {
                CountingDataSource.trace().event("propertyOrigin[" + index + "]:" + key);
                if (isolated && raw instanceof String value && value.contains("${DB_")) { reject("ORDINARY_DB_FALLBACK"); }
            }
        }
        if (source instanceof EnumerablePropertySource<?> enumerable) {
            for (String key : enumerable.getPropertyNames()) {
                String canonical = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(java.util.Locale.ROOT);
                if (canonical.startsWith("springdatasource")) {
                    if (!SOURCE_KEYS.contains(canonical.substring("springdatasource".length()))) {
                        reject("UNAPPROVED_DATASOURCE_PROPERTY");
                    }
                }
                if (canonical.startsWith("springdatasource") || canonical.startsWith("testdb")) {
                    Object raw = source.getProperty(key);
                    if (isolated && raw instanceof String value && value.contains("${DB_")) { reject("ORDINARY_DB_FALLBACK"); }
                }
                if (canonical.startsWith("springsqlinit") && !canonical.equals("springsqlinitmode")) {
                    reject("SQL_SCRIPT_CONFIGURATION");
                }
            }
        }
    }

    private static String required(ConfigurableEnvironment env, String name) {
        String value = env.getProperty(name);
        if (value == null || value.isBlank()) { reject("MISSING_" + name); }
        if (!value.equals(value.trim()) || value.contains("${")) { reject("INVALID_REQUIRED_VALUE"); }
        return value;
    }

    private static String bound(ConfigurableEnvironment env, String key) {
        return Binder.get(env).bind(key, String.class).orElse(null);
    }

    private static void checkUrl(String url, String host, String port, String name) {
        if (url == null) { reject("MISSING_JDBC_URL"); }
        if (url.toLowerCase(java.util.Locale.ROOT).contains("dormitory_management")) { reject("FORMAL_DATABASE"); }
        Matcher match = URL_PATTERN.matcher(url);
        if (!match.matches()) { reject("AMBIGUOUS_OR_UNAPPROVED_JDBC_URL"); }
        if (!host.equals(match.group(1)) || !port.equals(match.group(2)) || !name.equals(match.group(3))) {
            reject("JDBC_TARGET_MISMATCH");
        }
    }

    private static void requireEqual(String expected, String actual, String code) {
        if (!expected.equals(actual)) { reject(code); }
    }

    public static void reject(String code) {
        if (CountingDataSource.trace().count("guardEntered") == 0) { CountingDataSource.trace().event("guardEntered"); }
        CountingDataSource.trace().reject(code);
        throw new Rejected(code);
    }

    public static final class Rejected extends IllegalStateException {
        private Rejected(String code) { super("TEST_DATABASE_GUARD_REJECTED:" + code); }
    }

    public static final class ApprovedTarget {
        private final String host, port, database, username, password, url;
        private ApprovedTarget(String host, String port, String database, String username, String password, String url) {
            this.host = host; this.port = port; this.database = database;
            this.username = username; this.password = password; this.url = url;
        }
        public boolean sameAs(ApprovedTarget other) {
            return other != null && host.equals(other.host) && port.equals(other.port)
                    && database.equals(other.database) && username.equals(other.username)
                    && password.equals(other.password) && url.equals(other.url);
        }
        @Override public String toString() { return "ApprovedTarget[synthetic-only;credentials-redacted]"; }
    }
}

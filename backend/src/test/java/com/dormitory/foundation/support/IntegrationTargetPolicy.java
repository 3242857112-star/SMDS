package com.dormitory.foundation.support;

import java.util.Set;
import org.springframework.core.env.ConfigurableEnvironment;

/** A remains candidate-only. Real B/C permits also require the separate operational approval gate. */
public final class IntegrationTargetPolicy {
    public static final String HOST = "127.0.0.1";
    public static final String PORT = "3306";
    public static final String NAME = "smds_test_member5_foundation_it";
    public static final String URL = "jdbc:mysql://" + HOST + ":" + PORT + "/" + NAME;
    public static final String USER_B = "smds_it_member5_b";
    public static final String USER_C = "smds_it_member5_c";
    // Not a database password: accepted solely by this no-connection batch.
    public static final String SYNTHETIC_SECRET = "synthetic-batch1b-a-no-connection";

    public static final String AUTH_DB = "smds_test_member5_auth_it";
    public static final String AUTH_USER = "smds_it_member5_auth";
    public static final String AUTH_FIXTURE_USER = "smds_it_member5_auth_fixture";

    public static final String MAPPER_DB = "smds_test_member5_mapper_it";
    public static final String MAPPER_READ = "smds_it_member5_map_read";
    public static final String MAPPER_WRITE = "smds_it_member5_map_write";

    private IntegrationTargetPolicy() { }

    static Permit validateCandidate(ConfigurableEnvironment env) {
        return validate(env, false);
    }

    static Permit validateReal(ConfigurableEnvironment env) {
        return validate(env, true);
    }

    private static Permit validate(ConfigurableEnvironment env, boolean real) {
        if (!Set.of(env.getActiveProfiles()).equals(Set.of("test-it"))) {
            TestDatabaseGuard.reject("INTEGRATION_PROFILE_NOT_ISOLATED");
        }
        String host = required(env, "TEST_DB_HOST");
        String port = required(env, "TEST_DB_PORT");
        String name = required(env, "TEST_DB_NAME");
        String user = required(env, "TEST_DB_USERNAME");
        String secret = required(env, "TEST_DB_PASSWORD");
        if (name.equalsIgnoreCase("dormitory_management")) { TestDatabaseGuard.reject("FORMAL_DATABASE"); }
        if (!name.matches("smds_test_[a-z][a-z0-9]{0,15}_[a-z][a-z0-9_]{0,31}")) {
            TestDatabaseGuard.reject("DATABASE_PREFIX");
        }
        String candidate = required(env, "smds.it.account-stage");
        boolean auth = real && Set.of("AUTH", "AUTH_FIXTURE").contains(candidate);
        boolean mapper = real && Set.of("MAPPER_READ", "MAPPER_WRITE").contains(candidate);
        if (!HOST.equals(host) || !PORT.equals(port) || !(mapper ? MAPPER_DB : auth ? AUTH_DB : NAME).equals(name)) {
            TestDatabaseGuard.reject("INTEGRATION_TARGET_MISMATCH");
        }
        if (!mapper && !auth && !Set.of("B", "C").contains(candidate)) { TestDatabaseGuard.reject("CANDIDATE_STAGE_NOT_ADMITTED"); }
        String expectedUser = switch (candidate) {
            case "B" -> USER_B;
            case "C" -> USER_C;
            case "AUTH" -> AUTH_USER;
            case "MAPPER_READ" -> MAPPER_READ;
            case "MAPPER_WRITE" -> MAPPER_WRITE;
            case "AUTH_FIXTURE" -> AUTH_FIXTURE_USER;
            default -> throw new IllegalStateException("UNAPPROVED_ACCOUNT_STAGE");
        };
        if (!expectedUser.equals(user)) {
            TestDatabaseGuard.reject("INTEGRATION_ACCOUNT_MISMATCH");
        }
        if (!real && !SYNTHETIC_SECRET.equals(secret)) { TestDatabaseGuard.reject("NON_SYNTHETIC_CREDENTIALS_NOT_ADMITTED"); }
        if (real && (!secret.matches("[A-Za-z0-9_-]{6,128}") || secret.equals(SYNTHETIC_SECRET)
                || secret.equals(TestDatabaseGuard.SYNTHETIC_SECRET))) { TestDatabaseGuard.reject("REAL_SECRET_SOURCE_INVALID"); }
        String runId = null;
        if (real) {
            if (!(mapper ? "MAPPER" : auth ? "AUTH" : candidate).equals(System.getProperty("smds.it.phase"))) { TestDatabaseGuard.reject("REAL_STAGE_ACCOUNT_MISMATCH"); }
            runId = required(env, "TEST_DB_RUN_ID");
            try { if (!java.util.UUID.fromString(runId).toString().equals(runId)) { throw new IllegalArgumentException(); } }
            catch (IllegalArgumentException ex) { TestDatabaseGuard.reject("REAL_RUN_ID_INVALID"); }
        }
        if (env.containsProperty("TEST_DB_URL") || env.containsProperty("test.db.url")) {
            TestDatabaseGuard.reject("TEST_DB_URL_NOT_ADMITTED");
        }
        String url = required(env, "smds.it.jdbc-url");
        if (url.toLowerCase(java.util.Locale.ROOT).contains("dormitory_management")) {
            TestDatabaseGuard.reject("FORMAL_DATABASE");
        }
        if (!("jdbc:mysql://" + HOST + ":" + PORT + "/" + name).equals(url)) { TestDatabaseGuard.reject("INTEGRATION_JDBC_URL_MISMATCH"); }
        return new Permit(candidate, host, port, name, user, secret, url, real, runId);
    }

    private static String required(ConfigurableEnvironment env, String key) {
        String value = env.getProperty(key);
        if (value == null || value.isBlank()) { TestDatabaseGuard.reject("MISSING_" + key); }
        if (!value.equals(value.trim()) || value.contains("${")) { TestDatabaseGuard.reject("INVALID_REQUIRED_VALUE"); }
        return value;
    }

    public static final class Permit {
        private final String candidate, host, port, name, user, secret, url;
        private final boolean real;
        private final String runId;
        private Permit(String candidate, String host, String port, String name, String user, String secret, String url,
                boolean real, String runId) {
            this.candidate = candidate; this.host = host; this.port = port; this.name = name;
            this.user = user; this.secret = secret; this.url = url;
            this.real = real; this.runId = runId;
        }
        public String candidateStage() { return candidate; }
        public boolean realExecution() { return real; }
        public String runId() { return runId; }
        public String account() { return user; }
        public String database() { return name; }
        public boolean readOnly() { return Set.of("B", "AUTH", "MAPPER_READ").contains(candidate); }
        void configurePool(com.zaxxer.hikari.HikariDataSource pool) {
            if (!real) { TestDatabaseGuard.reject("NOT_A_REAL_PERMIT"); }
            pool.setMinimumIdle(0); pool.setMaximumPoolSize(2);
            pool.setConnectionTimeout(5000); pool.setValidationTimeout(3000);
            pool.setInitializationFailTimeout(-1);
            pool.setReadOnly(readOnly());
            pool.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
            pool.setPoolName("smds-isolated-" + candidate);
        }
        java.sql.Connection openPhysical() throws java.sql.SQLException {
            if (!real) { TestDatabaseGuard.reject("NOT_A_REAL_PERMIT"); }
            var p = new java.util.Properties();
            p.setProperty("user", user); p.setProperty("password", secret);
            p.setProperty("connectTimeout", "5000"); p.setProperty("socketTimeout", "10000");
            p.setProperty("sslMode", "REQUIRED"); p.setProperty("allowMultiQueries", "false");
            p.setProperty("allowPublicKeyRetrieval", "false");
            return new com.mysql.cj.jdbc.Driver().connect(url, p);
        }
        public boolean sameAs(Permit other) {
            return other != null && candidate.equals(other.candidate) && host.equals(other.host)
                    && port.equals(other.port) && name.equals(other.name) && user.equals(other.user)
                    && secret.equals(other.secret) && url.equals(other.url) && real == other.real
                    && java.util.Objects.equals(runId, other.runId);
        }
        @Override public String toString() { return "Permit[mode=" + (real ? "approved-real" : "candidate-only") + ";credentials-redacted]"; }
    }
}

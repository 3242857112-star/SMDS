package com.dormitory.foundation.it;

import com.dormitory.foundation.support.CountingDataSource;
import com.dormitory.foundation.support.GuardedIntegrationDataSource;
import com.dormitory.foundation.support.IntegrationTargetPolicy;
import com.dormitory.foundation.support.IsolatedIntegrationDatabaseTest;
import com.dormitory.foundation.support.IsolatedTestBootstrap;
import com.dormitory.foundation.support.TestDatabaseGuard;
import java.lang.reflect.Modifier;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.annotation.DirtiesContext.HierarchyMode;
import static org.junit.jupiter.api.Assertions.*;

/** Failsafe-only A-stage tests. Never constructs Hikari, a MySQL driver, Socket or DriverManager. */
class IsolatedEnvironmentIT {
    private record BadInput(String name, Consumer<Map<String, Object>> change, String reason) {
        @Override public String toString() { return name; }
    }

    @BeforeAll static void explicitAStageOnly() {
        TestDatabaseGuard.requireIntegrationExecution(environment(values()));
    }
    @BeforeEach void resetTrace() { CountingDataSource.reset(); }
    @org.junit.jupiter.api.AfterEach void recordEveryExecutedCase(org.junit.jupiter.api.TestInfo info) {
        zeroPhysical();
        var trace = CountingDataSource.trace();
        System.out.println("BA_CASE " + info.getDisplayName() + " rejection=" + trace.rejection()
                + " " + trace.summary() + " blockingFactory=" + trace.count("blockingConnectionFactoryCalled")
                + " realPoolConstructed=" + trace.count("realPoolConstructed")
                + " realConnectionOpened=" + trace.count("realConnectionOpened")
                + " maliciousExecuted=" + trace.count("baMaliciousExecuted"));
    }

    private static Map<String, Object> values() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("TEST_DB_HOST", IntegrationTargetPolicy.HOST);
        m.put("TEST_DB_PORT", IntegrationTargetPolicy.PORT);
        m.put("TEST_DB_NAME", IntegrationTargetPolicy.NAME);
        m.put("TEST_DB_USERNAME", IntegrationTargetPolicy.USER_B);
        m.put("TEST_DB_PASSWORD", IntegrationTargetPolicy.SYNTHETIC_SECRET);
        m.put("smds.it.account-stage", "B");
        m.put("smds.it.jdbc-url", IntegrationTargetPolicy.URL);
        m.put("smds.it.enabled", "true");
        m.put("smds.it.phase", "A");
        m.put("spring.sql.init.mode", "never");
        m.put("spring.flyway.enabled", "false");
        m.put("spring.liquibase.enabled", "false");
        m.put("spring.autoconfigure.exclude", String.join(",", TestDatabaseGuard.EXCLUSIONS));
        return m;
    }
    private static MockEnvironment environment(Map<String, Object> properties) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test-it");
        env.getPropertySources().addFirst(new MapPropertySource("candidate-fixture", properties));
        return env;
    }
    private static BadInput bad(String key, Object value, String reason) {
        return new BadInput(key, m -> m.put(key, value), reason);
    }

    static Stream<BadInput> badInputs() {
        List<BadInput> inputs = new ArrayList<>();
        for (String key : List.of("TEST_DB_HOST", "TEST_DB_PORT", "TEST_DB_NAME", "TEST_DB_USERNAME", "TEST_DB_PASSWORD")) {
            inputs.add(new BadInput("missing:" + key, m -> m.remove(key), "MISSING_" + key));
            inputs.add(new BadInput("blank:" + key, m -> m.put(key, "  "), "MISSING_" + key));
            inputs.add(new BadInput("placeholder:" + key, m -> m.put(key, "${unprovided.fixture.key}"),
                    "UNRESOLVED_OR_UNBINDABLE_CONFIGURATION"));
        }
        inputs.add(bad("TEST_DB_NAME", "dormitory_management", "FORMAL_DATABASE"));
        inputs.add(bad("TEST_DB_NAME", "DORMITORY_MANAGEMENT", "FORMAL_DATABASE"));
        inputs.add(bad("TEST_DB_NAME", "wrong_name", "DATABASE_PREFIX"));
        inputs.add(bad("TEST_DB_NAME", "smds_test_member5_other", "INTEGRATION_TARGET_MISMATCH"));
        for (String host : List.of("localhost", "::1", "127.0.0.2", "smds.invalid")) {
            inputs.add(new BadInput("host:" + host, m -> m.put("TEST_DB_HOST", host), "INTEGRATION_TARGET_MISMATCH"));
        }
        inputs.add(bad("TEST_DB_PORT", "13306", "INTEGRATION_TARGET_MISMATCH"));
        for (String url : List.of("jdbc:mysql://127.0.0.1:3306/", "jdbc:mysql://127.0.0.1,127.0.0.2:3306/" + IntegrationTargetPolicy.NAME,
                IntegrationTargetPolicy.URL + "?allowMultiQueries=true", "jdbc:mysql://user@127.0.0.1:3306/" + IntegrationTargetPolicy.NAME,
                "jdbc:mysql://[::1]:3306/" + IntegrationTargetPolicy.NAME, IntegrationTargetPolicy.URL + "/other")) {
            inputs.add(new BadInput("ambiguous-jdbc:" + inputs.size(), m -> m.put("smds.it.jdbc-url", url),
                    "INTEGRATION_JDBC_URL_MISMATCH"));
        }
        inputs.add(bad("smds.it.jdbc-url", "jdbc:mysql://127.0.0.1:3306/dormitory_management", "FORMAL_DATABASE"));
        for (String user : List.of("root", "production_account_fixture", "smds_it_setup_member5", IntegrationTargetPolicy.USER_C)) {
            inputs.add(new BadInput("account:" + user, m -> m.put("TEST_DB_USERNAME", user), "INTEGRATION_ACCOUNT_MISMATCH"));
        }
        inputs.add(new BadInput("B-account-in-C", m -> m.put("smds.it.account-stage", "C"), "INTEGRATION_ACCOUNT_MISMATCH"));
        inputs.add(bad("TEST_DB_PASSWORD", "not-the-synthetic-fixture", "NON_SYNTHETIC_CREDENTIALS_NOT_ADMITTED"));
        inputs.add(bad("TEST_DB_URL", IntegrationTargetPolicy.URL, "TEST_DB_URL_NOT_ADMITTED"));
        inputs.add(new BadInput("DB-star-fallback", m -> {
            for (String suffix : List.of("HOST", "PORT", "NAME", "USERNAME", "PASSWORD")) {
                m.put("DB_" + suffix, m.remove("TEST_DB_" + suffix));
            }
        }, "MISSING_TEST_DB_HOST"));
        for (String key : List.of("spring.datasource.url", "spring.datasource.hikari.jdbc-url",
                "spring.datasource.hikari.username", "spring.datasource.hikari.password", "spring.datasource.type")) {
            inputs.add(bad(key, "unapproved-fixture", "INTEGRATION_DATASOURCE_OVERRIDE"));
        }
        // These keys are rejected by the existing source admission gate, before candidate binding.
        for (String key : List.of("spring.datasource.jndi-name", "spring.datasource.hikari.connection-init-sql", "spring.datasource.hikari.data-source-properties",
                "spring.datasource.hikari.schema", "spring.datasource.hikari.catalog")) {
            inputs.add(bad(key, "unapproved-fixture", "UNAPPROVED_DATASOURCE_PROPERTY"));
        }
        inputs.add(bad("spring.sql.init.mode", "always", "SQL_INITIALIZATION"));
        inputs.add(bad("spring.sql.init.schema-locations", "not-executed.sql", "SQL_SCRIPT_CONFIGURATION"));
        inputs.add(bad("spring.flyway.enabled", "true", "AUTOMATIC_DDL"));
        inputs.add(bad("spring.liquibase.enabled", "true", "AUTOMATIC_DDL"));
        inputs.add(bad("spring.autoconfigure.exclude", "", "AUTO_CONFIGURATION_NOT_QUARANTINED"));
        inputs.add(bad("context.initializer.classes", "unapproved.Initializer", "INITIALIZER_PROPERTY_NOT_ADMITTED"));
        return inputs.stream();
    }

    @ParameterizedTest(name = "pure candidate: {0}") @MethodSource("badInputs")
    void invalidCandidateIsRejectedWithoutConstructingAnyDataSource(BadInput input) {
        Map<String, Object> m = values(); input.change.accept(m);
        var ex = assertThrows(TestDatabaseGuard.Rejected.class,
                () -> TestDatabaseGuard.validateIntegrationCandidate(environment(m)));
        assertEquals("TEST_DATABASE_GUARD_REJECTED:" + input.reason, ex.getMessage());
        denied("PURE:" + input.name, input.reason, true);
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"B", "C"})
    void correctBCandidatePoliciesAreImmutableButNotConnectionPermits(String candidate) {
        Map<String, Object> m = values(); m.put("smds.it.account-stage", candidate);
        m.put("TEST_DB_USERNAME", candidate.equals("B") ? IntegrationTargetPolicy.USER_B : IntegrationTargetPolicy.USER_C);
        var env = environment(m);
        var permit = TestDatabaseGuard.validateIntegrationCandidate(env);
        assertEquals(candidate, permit.candidateStage());
        assertTrue(Modifier.isFinal(permit.getClass().getModifiers()));
        for (var field : permit.getClass().getDeclaredFields()) {
            assertTrue(Modifier.isPrivate(field.getModifiers())); assertTrue(Modifier.isFinal(field.getModifiers()));
        }
        for (var ctor : permit.getClass().getDeclaredConstructors()) { assertTrue(Modifier.isPrivate(ctor.getModifiers())); }
        assertFalse(permit.toString().contains(IntegrationTargetPolicy.SYNTHETIC_SECRET));
        var same = TestDatabaseGuard.validateIntegrationCandidate(env); assertTrue(permit.sameAs(same));
        m.put("smds.it.account-stage", candidate.equals("B") ? "C" : "B");
        m.put("TEST_DB_USERNAME", candidate.equals("B") ? IntegrationTargetPolicy.USER_C : IntegrationTargetPolicy.USER_B);
        assertFalse(permit.sameAs(TestDatabaseGuard.validateIntegrationCandidate(env)));
        zeroPhysical();
        System.out.println("BA_POLICY_OK candidate=" + candidate + " connectionAuthorized=false " + CountingDataSource.trace().summary());
    }

    @IsolatedIntegrationDatabaseTest
    static class ApprovedFixture {
        @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
            // Positive Boot controls must obtain URL/init/exclusion settings from the actual YAML.
            values().forEach((key, value) -> {
                if (key.startsWith("TEST_DB_") || key.equals("smds.it.account-stage")) {
                    registry.add(key, () -> value);
                }
            });
        }
    }

    private static void rejectContext(String name, String reason, Consumer<ConfigurableEnvironment> change,
            Consumer<BeanDefinitionRegistry> definitions, Consumer<org.springframework.boot.SpringApplication> app) throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app, env -> { }, ctx -> change.accept(ctx.getEnvironment()), definitions)) {
            TestContextManager manager = new TestContextManager(ApprovedFixture.class);
            try {
                RuntimeException ex = assertThrows(RuntimeException.class, () -> manager.getTestContext().getApplicationContext());
                assertTrue(hasGuardCause(ex));
                denied("BOOT:" + name, reason, true);
            } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
        }
    }
    private static boolean hasGuardCause(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) { if (t instanceof TestDatabaseGuard.Rejected) { return true; } }
        return false;
    }

    @ParameterizedTest(name = "Boot candidate: {0}") @MethodSource("badInputs")
    void invalidCandidatesAlsoHitTheActualLoaderBeforeFactory(BadInput input) throws Exception {
        rejectContext(input.name, input.reason, env -> {
            // Replace values at their real dynamic source: missing means absent, not merely lower priority.
            env.getPropertySources().remove("Dynamic Test Properties");
            Map<String, Object> m = values(); input.change.accept(m);
            env.getPropertySources().addFirst(new MapPropertySource("boot-candidate-fixture", m));
        }, registry -> { }, app -> { });
    }

    @Test void unknownInitializerCannotRun() throws Exception {
        rejectContext("initializer-list", "UNAPPROVED_APPLICATION_INITIALIZER", env -> { }, r -> { },
                app -> app.addInitializers(new ForeignInitializer()));
    }
    public static final class ForeignInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) { CountingDataSource.trace().event("baMaliciousExecuted"); }
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void unknownPropertySourcesAreClosed(boolean enumerable) throws Exception {
        rejectContext("unknown-source:" + enumerable, enumerable ? "UNAPPROVED_ENUMERABLE_SOURCE" : "UNAPPROVED_NON_ENUMERABLE_SOURCE",
                env -> env.getPropertySources().addFirst(enumerable
                        ? new MapPropertySource("foreign-enumerable", Map.of("TEST_DB_NAME", "dormitory_management")) { }
                        : new PropertySource<String>("foreign-opaque", "dormitory_management") {
                            @Override public Object getProperty(String name) { return name.equals("TEST_DB_NAME") ? getSource() : null; }
                        }), r -> { }, app -> { });
    }

    public static class ForeignProcessor implements BeanFactoryPostProcessor {
        public ForeignProcessor() { CountingDataSource.trace().event("baMaliciousConstructed"); }
        @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) { CountingDataSource.trace().event("baMaliciousExecuted"); }
    }
    public static class ForeignRegistryProcessor implements BeanDefinitionRegistryPostProcessor {
        public ForeignRegistryProcessor() { CountingDataSource.trace().event("baMaliciousConstructed"); }
        @Override public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) { CountingDataSource.trace().event("baMaliciousExecuted"); }
        @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) { CountingDataSource.trace().event("baMaliciousExecuted"); }
    }
    public static class ForeignFactory implements FactoryBean<DataSource> {
        public ForeignFactory() { CountingDataSource.trace().event("baMaliciousConstructed"); }
        @Override public DataSource getObject() { CountingDataSource.trace().event("baMaliciousExecuted"); return null; }
        @Override public Class<?> getObjectType() { CountingDataSource.trace().event("baMaliciousExecuted"); return DataSource.class; }
    }
    public static class ForeignRegistrar implements DynamicPropertyRegistrar {
        public ForeignRegistrar() { CountingDataSource.trace().event("baMaliciousConstructed"); }
        @Override public void accept(DynamicPropertyRegistry registry) { CountingDataSource.trace().event("baMaliciousExecuted"); }
    }
    public static class ForeignDataSource extends AbstractDataSource {
        public ForeignDataSource() { CountingDataSource.trace().event("baMaliciousConstructed"); }
        @Override public Connection getConnection() throws SQLException { throw new SQLException("FOREIGN_BLOCKED"); }
        @Override public Connection getConnection(String u, String p) throws SQLException { throw new SQLException("FOREIGN_BLOCKED"); }
    }
    static Stream<Arguments> badDefinitions() {
        return Stream.of(Arguments.of(ForeignProcessor.class, "UNAPPROVED_FACTORY_PROCESSOR_DEFINITION"),
                Arguments.of(ForeignRegistryProcessor.class, "UNAPPROVED_REGISTRY_PROCESSOR_DEFINITION"),
                Arguments.of(ForeignFactory.class, "FACTORY_BEAN_DEFINITION_NOT_ADMITTED"),
                Arguments.of(ForeignRegistrar.class, "DYNAMIC_REGISTRAR_DEFINITION_NOT_ADMITTED"),
                Arguments.of(ForeignDataSource.class, "DATASOURCE_DEFINITION_NOT_ADMITTED"));
    }
    @ParameterizedTest @MethodSource("badDefinitions")
    void rejectsCapabilityAtRealCCPPRegistration(Class<?> type, String reason) throws Exception {
        rejectContext(type.getSimpleName(), reason, env -> { }, registry -> {
            CountingDataSource.trace().event("baRegistrationAttempted");
            registry.registerBeanDefinition("foreignCapability", new RootBeanDefinition(type));
        }, app -> { });
        assertEquals(1, CountingDataSource.trace().count("configurationParsingHook"));
        assertEquals(1, CountingDataSource.trace().count("baRegistrationAttempted"));
        assertEquals(0, CountingDataSource.trace().count("beanFactoryGate"));
        assertEquals(0, CountingDataSource.trace().count("baMaliciousConstructed"));
    }

    @Test void lateButOtherwiseValidBCandidateReplacementIsRejected() throws Exception {
        var environment = new java.util.concurrent.atomic.AtomicReference<ConfigurableEnvironment>();
        try (var scope = IsolatedTestBootstrap.probes(app -> { }, env -> { },
                ctx -> environment.set(ctx.getEnvironment()), registry -> {
                    CountingDataSource.trace().event("baLateCandidateApplied");
                    environment.get().getPropertySources().addFirst(new MapPropertySource("late-valid-candidate", Map.of(
                            "smds.it.account-stage", "C", "TEST_DB_USERNAME", IntegrationTargetPolicy.USER_C)));
                })) {
            TestContextManager manager = new TestContextManager(ApprovedFixture.class);
            try {
                RuntimeException ex = assertThrows(RuntimeException.class, () -> manager.getTestContext().getApplicationContext());
                assertTrue(hasGuardCause(ex));
                assertEquals(1, CountingDataSource.trace().count("baLateCandidateApplied"));
                assertEquals(1, CountingDataSource.trace().count("configurationParsingHook"));
                assertEquals(1, CountingDataSource.trace().count("beanFactoryGate"));
                denied("BOOT:late-valid-candidate", "LATE_INTEGRATION_TARGET_CHANGE", true);
            } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
        }
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"test", "dev", "db", "prod", "db-check"})
    void mixedProfileCannotEnterCandidateMode(String extra) throws Exception {
        rejectContext("mixed-profile:" + extra, "INTEGRATION_PROFILE_NOT_ISOLATED",
                env -> env.setActiveProfiles("test-it", extra), r -> { }, app -> { });
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"test", "dev", "db", "prod", "db-check"})
    void ordinaryProfileCannotEnterCandidateMode(String profile) throws Exception {
        rejectContext("ordinary-profile:" + profile, "INTEGRATION_PROFILE_NOT_ISOLATED",
                env -> env.setActiveProfiles(profile), r -> { }, app -> { });
    }

    @Test void missingExecutionFlagCannotBorrowTheControlledEntry() throws Exception {
        String previous = System.getProperty("smds.it.enabled");
        try {
            System.clearProperty("smds.it.enabled");
            rejectContext("missing-execution-flag", "INTEGRATION_EXECUTION_NOT_ADMITTED", env -> { }, r -> { }, app -> { });
        } finally { restore("smds.it.enabled", previous); }
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"B", "C"})
    void realExecutionPhasesRemainUnimplemented(String phase) throws Exception {
        String original = System.getProperty("smds.it.phase");
        try {
            System.setProperty("smds.it.phase", phase);
            rejectContext("real-phase:" + phase, "REAL_CONNECTION_NOT_IMPLEMENTED", env -> { }, r -> { }, app -> { });
        } finally { restore("smds.it.phase", original); }
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"B", "C"})
    void approvedContextHasOnlyBlockingDataSource(String candidate) throws Exception {
        withContext(candidate, (context, ds) -> {
            assertEquals(1, context.getBeansOfType(DataSource.class).size());
            assertEquals(1, CountingDataSource.trace().count("delegateFactoryCalled"));
            assertEquals(1, CountingDataSource.trace().count("dataSourceConstructed"));
            assertEquals(1, CountingDataSource.trace().count("initCallbackCalled"));
            assertFalse(ds.isWrapperFor(DataSource.class));
            assertEquals("INTEGRATION_UNWRAP_BLOCKED", assertThrows(SQLException.class, () -> ds.unwrap(DataSource.class)).getMessage());
            assertEquals("REAL_CONNECTION_NOT_IMPLEMENTED", assertThrows(SQLException.class, ds::getConnection).getMessage());
            assertEquals("ALTERNATE_CREDENTIALS_NOT_ADMITTED",
                    guardReason(assertThrows(TestDatabaseGuard.Rejected.class, () -> ds.getConnection("replacement", "synthetic"))));
            assertEquals(2, CountingDataSource.trace().count("getConnectionCalls"));
            assertEquals(1, CountingDataSource.trace().count("blockingConnectionFactoryCalled"));
            zeroPhysical();
            System.out.println("BA_BLOCKED_POSITIVE candidate=" + candidate + " " + CountingDataSource.trace().summary());
        });
    }

    @Test void borrowingRechecksLateMutation() throws Exception {
        withContext("B", (context, ds) -> {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("late-borrow-fixture",
                    Map.of("TEST_DB_HOST", "localhost")));
            assertEquals("INTEGRATION_TARGET_MISMATCH", guardReason(assertThrows(TestDatabaseGuard.Rejected.class, ds::getConnection)));
            assertEquals(0, CountingDataSource.trace().count("blockingConnectionFactoryCalled")); zeroPhysical();
            denied("BORROW:late-invalid-target", "INTEGRATION_TARGET_MISMATCH", false);
        });
    }

    @Test void borrowingRejectsAnOtherwiseValidDifferentPermit() throws Exception {
        withContext("B", (context, ds) -> {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("late-valid-borrow-fixture", Map.of(
                    "smds.it.account-stage", "C", "TEST_DB_USERNAME", IntegrationTargetPolicy.USER_C)));
            assertEquals("INTEGRATION_BORROW_TARGET_CHANGED", guardReason(assertThrows(TestDatabaseGuard.Rejected.class, ds::getConnection)));
            assertEquals(0, CountingDataSource.trace().count("blockingConnectionFactoryCalled"));
            denied("BORROW:late-valid-candidate", "INTEGRATION_BORROW_TARGET_CHANGED", false);
        });
    }

    @Test void borrowingRechecksExecutionMode() throws Exception {
        withContext("B", (context, ds) -> {
            String previous = System.getProperty("smds.it.phase");
            try {
                System.setProperty("smds.it.phase", "B");
                assertEquals("REAL_CONNECTION_NOT_IMPLEMENTED", guardReason(assertThrows(TestDatabaseGuard.Rejected.class, ds::getConnection)));
                assertEquals(0, CountingDataSource.trace().count("blockingConnectionFactoryCalled"));
                denied("BORROW:execution-phase-changed", "REAL_CONNECTION_NOT_IMPLEMENTED", false);
            } finally { restore("smds.it.phase", previous); }
        });
    }

    @Test void lateOpaqueSourceIsAdmittedBeforeAnyOfItsGettersCanRun() throws Exception {
        withContext("B", (context, ds) -> {
            context.getEnvironment().getPropertySources().addLast(new PropertySource<String>("late-opaque", "not-used") {
                @Override public Object getProperty(String name) {
                    CountingDataSource.trace().event("baOpaqueGetterCalled"); return null;
                }
            });
            assertEquals("UNAPPROVED_NON_ENUMERABLE_SOURCE", guardReason(assertThrows(TestDatabaseGuard.Rejected.class, ds::getConnection)));
            assertEquals(0, CountingDataSource.trace().count("baOpaqueGetterCalled"));
            assertEquals(0, CountingDataSource.trace().count("blockingConnectionFactoryCalled"));
            denied("BORROW:late-opaque-source", "UNAPPROVED_NON_ENUMERABLE_SOURCE", false);
        });
    }

    @Test void closedSourceCannotBeBorrowed() throws Exception {
        withContext("B", (context, ds) -> {
            ds.close();
            assertEquals("INTEGRATION_DATASOURCE_CLOSED", guardReason(assertThrows(TestDatabaseGuard.Rejected.class, ds::getConnection)));
            assertEquals(0, CountingDataSource.trace().count("blockingConnectionFactoryCalled")); zeroPhysical();
        });
    }

    private interface ContextCheck { void check(ConfigurableApplicationContext context, GuardedIntegrationDataSource ds) throws Exception; }
    private static void withContext(String candidate, ContextCheck check) throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app -> { }, env -> { }, context -> {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("candidate-stage-fixture", Map.of(
                    "smds.it.account-stage", candidate,
                    "TEST_DB_USERNAME", candidate.equals("B") ? IntegrationTargetPolicy.USER_B : IntegrationTargetPolicy.USER_C)));
        })) {
            TestContextManager manager = new TestContextManager(ApprovedFixture.class);
            try {
                var context = (ConfigurableApplicationContext) manager.getTestContext().getApplicationContext();
                check.check(context, context.getBean(GuardedIntegrationDataSource.class));
            } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
        }
    }
    private static void restore(String key, String value) { if (value == null) { System.clearProperty(key); } else { System.setProperty(key, value); } }
    private static String guardReason(TestDatabaseGuard.Rejected ex) { return ex.getMessage().substring("TEST_DATABASE_GUARD_REJECTED:".length()); }
    private static void zeroPhysical() {
        assertEquals(0, CountingDataSource.trace().count("driverConnectCalls"));
        assertEquals(0, CountingDataSource.trace().count("realPoolConstructed"));
        assertEquals(0, CountingDataSource.trace().count("realConnectionOpened"));
        assertEquals(0, CountingDataSource.trace().count("baMaliciousExecuted"));
    }
    private static void denied(String name, String reason, boolean beforeFactory) {
        var t = CountingDataSource.trace();
        assertEquals(reason, t.rejection()); assertTrue(t.count("guardEntered") > 0); assertTrue(t.count("guardRejected") > 0);
        if (beforeFactory) {
            for (String key : List.of("delegateFactoryCalled", "dataSourceConstructed", "initCallbackCalled", "getConnectionCalls")) {
                assertEquals(0, t.count(key), key);
            }
        }
        zeroPhysical();
        System.out.println("BA_REJECT " + name + " expected=" + reason + " actual=" + t.rejection()
                + " beforeFactory=" + beforeFactory + " " + t.summary() + " realPoolConstructed=0 realConnectionOpened=0");
    }
}

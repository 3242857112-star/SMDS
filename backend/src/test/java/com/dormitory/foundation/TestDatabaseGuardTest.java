package com.dormitory.foundation;

import com.dormitory.foundation.support.CountingDataSource;
import com.dormitory.foundation.support.TestDatabaseGuard;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import static org.junit.jupiter.api.Assertions.*;

class TestDatabaseGuardTest {
    @BeforeEach void reset() { CountingDataSource.reset(); }

    static MockEnvironment valid() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");
        Map.ofEntries(Map.entry("TEST_DB_HOST", TestDatabaseGuard.HOST),
                Map.entry("TEST_DB_PORT", TestDatabaseGuard.PORT), Map.entry("TEST_DB_NAME", TestDatabaseGuard.NAME),
                Map.entry("TEST_DB_USERNAME", TestDatabaseGuard.USER),
                Map.entry("TEST_DB_PASSWORD", TestDatabaseGuard.SYNTHETIC_SECRET),
                Map.entry("spring.datasource.url", TestDatabaseGuard.URL),
                Map.entry("spring.datasource.username", TestDatabaseGuard.USER),
                Map.entry("spring.datasource.password", TestDatabaseGuard.SYNTHETIC_SECRET),
                Map.entry("spring.sql.init.mode", "never"),
                Map.entry("spring.autoconfigure.exclude", String.join(",", TestDatabaseGuard.EXCLUSIONS)))
                .forEach(env::setProperty);
        return env;
    }

    @Test void onlyFixedSyntheticTargetIsApprovedAndRedacted() {
        var approved = TestDatabaseGuard.validate(valid());
        assertTrue(approved.sameAs(TestDatabaseGuard.validate(valid())));
        assertFalse(approved.toString().contains(TestDatabaseGuard.SYNTHETIC_SECRET));
        assertEquals(0, CountingDataSource.trace().count("dataSourceConstructed"));
    }

    static Stream<Arguments> badValues() {
        return Stream.of(
                Arguments.of("TEST_DB_NAME", "dormitory_management"),
                Arguments.of("TEST_DB_NAME", "DORMITORY_MANAGEMENT"),
                Arguments.of("TEST_DB_NAME", "not_an_isolated_database"),
                Arguments.of("TEST_DB_NAME", "smds_test_MEMBER5_use"),
                Arguments.of("TEST_DB_NAME", "smds_test_member5_other"),
                Arguments.of("TEST_DB_NAME", ""),
                Arguments.of("TEST_DB_HOST", "127.0.0.1"),
                Arguments.of("TEST_DB_PORT", "3306"),
                Arguments.of("TEST_DB_USERNAME", "different_fictional_user"),
                Arguments.of("TEST_DB_PASSWORD", "different-synthetic-value"),
                Arguments.of("spring.datasource.url", "jdbc:mysql://other.invalid:13306/" + TestDatabaseGuard.NAME),
                Arguments.of("spring.datasource.url", "jdbc:mysql://smds.invalid:13307/" + TestDatabaseGuard.NAME),
                Arguments.of("spring.datasource.url", "jdbc:mysql://smds.invalid:13306/smds_test_member5_other"),
                Arguments.of("spring.datasource.url", "jdbc:mysql://smds.invalid,other.invalid:13306/" + TestDatabaseGuard.NAME),
                Arguments.of("spring.datasource.url", TestDatabaseGuard.URL + "/second"),
                Arguments.of("spring.datasource.url", TestDatabaseGuard.URL + "%2fother"),
                Arguments.of("spring.datasource.url", TestDatabaseGuard.URL + "?createDatabaseIfNotExist=true"),
                Arguments.of("spring.datasource.url", TestDatabaseGuard.URL + "?allowMultiQueries=true"),
                Arguments.of("spring.datasource.url", TestDatabaseGuard.URL + "?sessionVariables=sql_mode=''"),
                Arguments.of("spring.datasource.hikari.jdbc-url", TestDatabaseGuard.URL + "_other"),
                Arguments.of("spring.datasource.username", "different_fictional_user"),
                Arguments.of("spring.datasource.password", "different-synthetic-value"),
                Arguments.of("spring.datasource.hikari.username", "different_fictional_user"),
                Arguments.of("spring.datasource.hikari.password", "different-synthetic-value"),
                Arguments.of("spring.datasource.jndi-name", "unapproved-jndi"),
                Arguments.of("spring.datasource.hikari.data-source-class-name", "unapproved.Type"),
                Arguments.of("spring.datasource.hikari.connection-init-sql", "UNAPPROVED_INIT"),
                Arguments.of("spring.sql.init.mode", "always"),
                Arguments.of("spring.sql.init.schema-locations", "unapproved.sql"),
                Arguments.of("spring.jpa.hibernate.ddl-auto", "create"),
                Arguments.of("spring.autoconfigure.exclude", ""));
    }

    @ParameterizedTest(name = "reject configuration case {index}")
    @MethodSource("badValues")
    void rejectsWithoutConstructingAnything(String key, String value) {
        MockEnvironment env = valid().withProperty(key, value);
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertZeroConstruction();
    }

    static Stream<String> requiredKeys() {
        return Stream.of("TEST_DB_HOST", "TEST_DB_PORT", "TEST_DB_NAME", "TEST_DB_USERNAME", "TEST_DB_PASSWORD");
    }
    @ParameterizedTest @MethodSource("requiredKeys")
    void missingTestVariableNeverFallsBack(String key) {
        MockEnvironment env = valid();
        env.setProperty(key, "");
        env.setProperty(key.replace("TEST_", ""), "ordinary-variable-must-not-be-used");
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertZeroConstruction();
    }

    @Test void ordinaryVariableTemplateIsRejectedEvenWhenItResolvesToSameValue() {
        MockEnvironment env = valid().withProperty("DB_USERNAME", TestDatabaseGuard.USER)
                .withProperty("spring.datasource.username", "${DB_USERNAME}");
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertZeroConstruction();
    }

    @Test void testVariablesCannotAliasOrdinaryVariables() {
        MockEnvironment env = valid().withProperty("DB_HOST", TestDatabaseGuard.HOST)
                .withProperty("TEST_DB_HOST", "${DB_HOST}");
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertZeroConstruction();
    }

    static Stream<String> mixedProfiles() { return Stream.of("dev", "db", "prod", "db-check"); }
    @ParameterizedTest @MethodSource("mixedProfiles")
    void rejectsMixedProfiles(String profile) {
        MockEnvironment env = valid(); env.setActiveProfiles("test", profile);
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertZeroConstruction();
    }

    private static void assertZeroConstruction() {
        var trace = CountingDataSource.trace();
        assertTrue(trace.count("guardEntered") > 0);
        assertTrue(trace.count("guardRejected") > 0);
        for (String name : new String[]{"delegateFactoryCalled", "dataSourceConstructed", "initCallbackCalled",
                "getConnectionCalls", "driverConnectCalls", "runnerEntered"}) { assertEquals(0, trace.count(name), name); }
    }

    static Stream<Arguments> opaqueValues() {
        return Stream.of(
                Arguments.of("spring.datasource.url", "jdbc:mysql://smds.invalid:13306/dormitory_management"),
                Arguments.of("spring.datasource.jndi-name", "unapproved-jndi"),
                Arguments.of("spring.datasource.hikari.jdbc-url", TestDatabaseGuard.URL + "_other"),
                Arguments.of("TEST_DB_NAME", "dormitory_management"),
                Arguments.of("TEST_DB_HOST", "other.invalid"),
                Arguments.of("spring.sql.init.mode", "always"),
                Arguments.of("unrelated.custom.flag", "unknown-source-still-unapproved"));
    }

    @ParameterizedTest(name = "opaque source admission {index}") @MethodSource("opaqueValues")
    void unknownOpaqueSourceCannotBeSkipped(String key, String value) {
        MockEnvironment env = valid();
        env.getPropertySources().addFirst(new PropertySource<String>("opaque-fixture", value) {
            @Override public Object getProperty(String name) { return name.equals(key) ? getSource() : null; }
        });
        assertEquals(value, env.getProperty(key), "the fixture must actually override the effective value");
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertEquals("UNAPPROVED_NON_ENUMERABLE_SOURCE", CountingDataSource.trace().rejection());
        assertZeroConstruction();
    }

    @Test void frameworkNonEnumerableAggregateRemainsAccepted() {
        MockEnvironment env = valid();
        ConfigurationPropertySources.attach(env);
        assertFalse(env.getPropertySources().get("configurationProperties") instanceof org.springframework.core.env.EnumerablePropertySource<?>);
        assertNotNull(TestDatabaseGuard.validate(env));
        assertEquals(0, CountingDataSource.trace().count("guardRejected"));
    }

    @Test void initializerPropertyIsDeniedBeforeClassLoading() {
        MockEnvironment env = valid().withProperty("context.initializer.classes", "unapproved.Initializer");
        assertThrows(TestDatabaseGuard.Rejected.class, () -> TestDatabaseGuard.validate(env));
        assertEquals("INITIALIZER_PROPERTY_NOT_ADMITTED", CountingDataSource.trace().rejection());
        assertZeroConstruction();
    }
}

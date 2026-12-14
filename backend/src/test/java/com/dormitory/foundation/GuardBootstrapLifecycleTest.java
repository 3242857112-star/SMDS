package com.dormitory.foundation;

import com.dormitory.DormitoryApplication;
import com.dormitory.foundation.support.CountingDataSource;
import com.dormitory.foundation.support.GuardedTestDataSourceConfiguration;
import com.dormitory.foundation.support.IsolatedDatabaseTest;
import com.dormitory.foundation.support.TestDatabaseGuard;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootContextLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.springframework.test.annotation.DirtiesContext.HierarchyMode;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactories;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.dormitory.foundation.support.IsolatedTestBootstrap;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.PriorityOrdered;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import static org.junit.jupiter.api.Assertions.*;

/** Actual Boot/TestContext contexts; no Mockito and no real JDBC connection. */
@Execution(ExecutionMode.SAME_THREAD)
public class GuardBootstrapLifecycleTest {
    private static final String FORMAL_URL = "jdbc:mysql://smds.invalid:13306/dormitory_management";
    private static final String[] ZERO_EVENTS = {"delegateFactoryCalled", "dataSourceConstructed",
            "initCallbackCalled", "getConnectionCalls", "driverConnectCalls", "runnerEntered"};

    @BeforeEach void reset() { CountingDataSource.reset(); }

    @IsolatedDatabaseTest
    @TestPropertySource(properties = {
        "TEST_DB_HOST=" + TestDatabaseGuard.HOST, "TEST_DB_PORT=" + TestDatabaseGuard.PORT,
        "TEST_DB_NAME=" + TestDatabaseGuard.NAME, "TEST_DB_USERNAME=" + TestDatabaseGuard.USER})
    static abstract class SyntheticCase {
        @DynamicPropertySource static void syntheticSecret(DynamicPropertyRegistry registry) {
            registry.add("TEST_DB_PASSWORD", () -> TestDatabaseGuard.SYNTHETIC_SECRET);
        }
    }

    @TestPropertySource(properties = "smds.synthetic.case=control") static class Control extends SyntheticCase { }
    @TestPropertySource(properties = "TEST_DB_NAME=dormitory_management") static class Formal extends SyntheticCase { }
    @TestPropertySource(properties = "TEST_DB_NAME=DORMITORY_MANAGEMENT") static class FormalUpper extends SyntheticCase { }
    @TestPropertySource(properties = "TEST_DB_NAME=") static class MissingName extends SyntheticCase { }
    @TestPropertySource(properties = "TEST_DB_NAME=ordinary_database") static class BadPrefix extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=" + FORMAL_URL) static class TestPropertyOverride extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=jdbc:mysql://other.invalid:13306/smds_test_member5_foundation")
    static class HostMismatch extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=jdbc:mysql://smds.invalid:13307/smds_test_member5_foundation")
    static class PortMismatch extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=jdbc:mysql://smds.invalid:13306/smds_test_member5_other")
    static class SchemaMismatch extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=jdbc:mysql://smds.invalid,other.invalid:13306/smds_test_member5_foundation")
    static class MultiHost extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=" + TestDatabaseGuard.URL + "/second")
    static class MultiSchema extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.url=" + TestDatabaseGuard.URL + "%2Fsecond")
    static class EncodedDelimiter extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.hikari.jdbc-url=" + FORMAL_URL)
    static class HikariOverride extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.username=other_fictional_user")
    static class UsernameOverride extends SyntheticCase { }
    static class PasswordOverride extends SyntheticCase {
        @DynamicPropertySource static void differentSecret(DynamicPropertyRegistry registry) {
            registry.add("spring.datasource.password", () -> "other-synthetic-value");
        }
    }
    @TestPropertySource(properties = "spring.datasource.jndi-name=not-approved") static class Jndi extends SyntheticCase { }
    @TestPropertySource(properties = "spring.sql.init.mode=always") static class AutoSql extends SyntheticCase { }
    @TestPropertySource(properties = "spring.datasource.hikari.connection-init-sql=NOT_APPROVED")
    static class InitSql extends SyntheticCase { }
    @TestPropertySource(properties = "spring.autoconfigure.exclude=") static class MissingQuarantine extends SyntheticCase { }
    @ActiveProfiles(profiles = {"test", "prod"}, inheritProfiles = false) static class MixedProd extends SyntheticCase { }
    @ActiveProfiles(profiles = {"test", "db"}, inheritProfiles = false) static class MixedDb extends SyntheticCase { }
    @ActiveProfiles(profiles = {"test", "db-check"}, inheritProfiles = false) static class MixedCheck extends SyntheticCase { }
    @ActiveProfiles(profiles = {"test", "dev"}, inheritProfiles = false) static class MixedDev extends SyntheticCase { }

    static class DynamicOverride extends SyntheticCase {
        @DynamicPropertySource static void values(DynamicPropertyRegistry registry) {
            registry.add("spring.datasource.url", () -> FORMAL_URL);
        }
    }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE,
            properties = "spring.datasource.url=" + FORMAL_URL)
    static class BootPropertyOverride extends SyntheticCase { }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE,
            args = "--spring.datasource.url=" + FORMAL_URL)
    static class CommandLineOverride extends SyntheticCase { }

    @TestPropertySource(properties = "smds.synthetic.case=system") static class SystemOverride extends SyntheticCase { }
    @TestPropertySource(properties = "smds.synthetic.case=environment") static class EnvironmentOverride extends SyntheticCase { }

    @SpringBootTest(classes = DormitoryApplication.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
            properties = "spring.profiles.active=test")
    static class OrdinaryBootMisuse { }

    @SpringBootTest(classes = DormitoryApplication.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
            properties = "spring.profiles.active=TEST")
    static class UnknownProfileMisuse { }

    @SpringBootTest(classes = DormitoryApplication.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
            properties = {"spring.profiles.active=dev", "spring.datasource.url=" + FORMAL_URL})
    static class DevWithDataSourceMisuse { }

    @ContextConfiguration(loader = SpringBootContextLoader.class) static class MissingControlledLoader extends SyntheticCase { }
    @ContextConfiguration(initializers = UnreviewedInitializer.class) static class InitializerMisuse extends SyntheticCase { }
    public static class UnreviewedInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            CountingDataSource.trace().event("unreviewedInitializerCalled");
        }
    }

    @ContextCustomizerFactories(UnreviewedFactory.class) static class CustomizerMisuse extends SyntheticCase { }
    public static class UnreviewedFactory implements ContextCustomizerFactory {
        @Override public ContextCustomizer createContextCustomizer(Class<?> test, List<ContextConfigurationAttributes> attributes) {
            return (context, config) -> CountingDataSource.trace().event("unreviewedCustomizerCalled");
        }
    }

    static class BeanOverrideAttempt extends SyntheticCase {
        @MockitoBean(name = "guardedSyntheticDataSource") DataSource replacement;
    }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class, SecondDataSource.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class SecondPoolAttempt extends SyntheticCase { }
    @TestConfiguration(proxyBeanMethods = false) static class SecondDataSource {
        @Bean DataSource rogueDataSource() {
            CountingDataSource.trace().event("rogueFactoryCalled");
            return new CountingDataSource(CountingDataSource.trace());
        }
    }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class, RegistrarConfig.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class RegistrarConfigurationEntryAttempt extends SyntheticCase { }
    @TestConfiguration(proxyBeanMethods = false) static class RegistrarConfig {
        @Bean DynamicPropertyRegistrar lateTarget() {
            CountingDataSource.trace().event("registrarConstructed");
            return registry -> registry.add("spring.datasource.url", () -> FORMAL_URL);
        }
    }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class, PropertyConfig.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class PropertySourceConfigurationEntryAttempt extends SyntheticCase { }
    @TestConfiguration(proxyBeanMethods = false)
    @PropertySource("classpath:application-test.yml")
    static class PropertyConfig { }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class, ProcessorConfig.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class ProcessorConfigurationEntryAttempt extends SyntheticCase { }
    @TestConfiguration(proxyBeanMethods = false) static class ProcessorConfig {
        @Bean static BeanFactoryPostProcessor earlyProcessor() {
            return factory -> CountingDataSource.trace().event("unreviewedProcessorCalled");
        }
    }

    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class, FactoryConfig.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class FactoryConfigurationEntryAttempt extends SyntheticCase { }
    @TestConfiguration(proxyBeanMethods = false) static class FactoryConfig {
        @Bean FactoryBean<DataSource> factoryDataSource() {
            return new FactoryBean<>() {
                @Override public DataSource getObject() { return new CountingDataSource(CountingDataSource.trace()); }
                @Override public Class<?> getObjectType() { return DataSource.class; }
            };
        }
    }

    static Stream<Arguments> rejectedContexts() {
        return Stream.of(
            Arguments.of(Formal.class, "FORMAL_DATABASE"), Arguments.of(FormalUpper.class, "FORMAL_DATABASE"),
            Arguments.of(MissingName.class, "MISSING_TEST_DB_NAME"), Arguments.of(BadPrefix.class, "DATABASE_PREFIX"),
            Arguments.of(TestPropertyOverride.class, "FORMAL_DATABASE"), Arguments.of(HostMismatch.class, "JDBC_TARGET_MISMATCH"),
            Arguments.of(PortMismatch.class, "JDBC_TARGET_MISMATCH"), Arguments.of(SchemaMismatch.class, "JDBC_TARGET_MISMATCH"),
            Arguments.of(MultiHost.class, "AMBIGUOUS_OR_UNAPPROVED_JDBC_URL"),
            Arguments.of(MultiSchema.class, "AMBIGUOUS_OR_UNAPPROVED_JDBC_URL"),
            Arguments.of(EncodedDelimiter.class, "AMBIGUOUS_OR_UNAPPROVED_JDBC_URL"),
            Arguments.of(HikariOverride.class, "FORMAL_DATABASE"), Arguments.of(UsernameOverride.class, "USERNAME_SOURCE"),
            Arguments.of(PasswordOverride.class, "PASSWORD_SOURCE"), Arguments.of(Jndi.class, "UNAPPROVED_DATASOURCE_PROPERTY"),
            Arguments.of(AutoSql.class, "SQL_INITIALIZATION"), Arguments.of(InitSql.class, "UNAPPROVED_DATASOURCE_PROPERTY"),
            Arguments.of(MissingQuarantine.class, "AUTO_CONFIGURATION_NOT_QUARANTINED"),
            Arguments.of(MixedProd.class, "PROFILE_NOT_ISOLATED"), Arguments.of(MixedDb.class, "PROFILE_NOT_ISOLATED"),
            Arguments.of(MixedCheck.class, "PROFILE_NOT_ISOLATED"), Arguments.of(MixedDev.class, "PROFILE_NOT_ISOLATED"),
            Arguments.of(DynamicOverride.class, "FORMAL_DATABASE"), Arguments.of(BootPropertyOverride.class, "FORMAL_DATABASE"),
            Arguments.of(CommandLineOverride.class, "FORMAL_DATABASE"),
            Arguments.of(OrdinaryBootMisuse.class, "UNCONTROLLED_BOOT_DATABASE_MODE"),
            Arguments.of(UnknownProfileMisuse.class, "UNCONTROLLED_BOOT_DATABASE_MODE"),
            Arguments.of(DevWithDataSourceMisuse.class, "UNCONTROLLED_BOOT_DATABASE_MODE"),
            Arguments.of(MissingControlledLoader.class, "UNCONTROLLED_BOOT_DATABASE_MODE"),
            Arguments.of(InitializerMisuse.class, "UNAPPROVED_INITIALIZER"),
            Arguments.of(CustomizerMisuse.class, "CUSTOMIZER_FACTORY_OVERRIDE"),
            Arguments.of(BeanOverrideAttempt.class, "TEST_BEAN_OVERRIDE_NOT_ADMITTED"),
            Arguments.of(SecondPoolAttempt.class, "UNAPPROVED_CONFIGURATION"),
            Arguments.of(RegistrarConfigurationEntryAttempt.class, "UNAPPROVED_CONFIGURATION"),
            Arguments.of(PropertySourceConfigurationEntryAttempt.class, "UNAPPROVED_CONFIGURATION"),
            Arguments.of(ProcessorConfigurationEntryAttempt.class, "UNAPPROVED_CONFIGURATION"),
            Arguments.of(FactoryConfigurationEntryAttempt.class, "UNAPPROVED_CONFIGURATION"));
    }

    @ParameterizedTest(name = "TestContext rejection {index}: {0}")
    @MethodSource("rejectedContexts")
    void rejectsBeforeAnyFactoryOrConnection(Class<?> testClass, String reason) {
        assertRejected(testClass, reason);
    }

    private static void assertRejected(Class<?> testClass, String reason) {
        TestContextManager manager = new TestContextManager(testClass);
        try {
            RuntimeException ex = assertThrows(RuntimeException.class, () -> manager.getTestContext().getApplicationContext());
            assertTrue(hasGuardFailure(ex), "must reject through the guard, not an unrelated startup error");
            var trace = CountingDataSource.trace();
            assertEquals(reason, trace.rejection());
            assertTrue(trace.count("guardEntered") > 0);
            assertTrue(trace.count("guardRejected") > 0);
            for (String event : ZERO_EVENTS) { assertEquals(0, trace.count(event), event); }
            assertEquals(0, trace.count("rogueFactoryCalled"));
            assertEquals(0, trace.count("registrarConstructed"));
            assertEquals(0, trace.count("unreviewedInitializerCalled"));
            assertEquals(0, trace.count("unreviewedCustomizerCalled"));
            assertEquals(0, trace.count("unreviewedProcessorCalled"));
            System.out.println("LIFECYCLE_REJECT " + testClass.getSimpleName() + " reason=" + reason
                    + (reason.equals("UNAPPROVED_CONFIGURATION") ? " layer=CONFIGURATION_ENTRY_ONLY " : " ") + trace.summary());
        } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
    }

    private static boolean hasGuardFailure(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof TestDatabaseGuard.Rejected) { return true; }
        }
        return false;
    }

    @Test void validContextActuallyConstructsTheBlockingFactoryAndRunsInOrder() throws Exception {
        TestContextManager manager = new TestContextManager(Control.class);
        try {
            var context = manager.getTestContext().getApplicationContext();
            var sources = context.getBeansOfType(DataSource.class);
            assertEquals(1, sources.size());
            assertTrue(context.getBeansOfType(HikariDataSource.class).isEmpty());
            CountingDataSource source = assertInstanceOf(CountingDataSource.class, sources.values().iterator().next());
            var trace = CountingDataSource.trace();
            assertEquals(1, trace.count("delegateFactoryCalled"));
            assertEquals(1, trace.count("dataSourceConstructed"));
            assertEquals(1, trace.count("initCallbackCalled"));
            assertEquals(1, trace.count("runnerEntered"));
            assertEquals(0, trace.count("guardRejected"));
            List<String> events = trace.events();
            assertTrue(events.containsAll(List.of("environmentPrepared", "testContextCustomizer",
                    "applicationContextInitializer", "beforeRefresh", "beanFactoryGate", "guardEntered",
                    "delegateFactoryCalled", "dataSourceConstructed", "initCallbackCalled", "runnerEntered")));
            assertTrue(events.indexOf("environmentPrepared") < events.indexOf("beforeRefresh"));
            assertTrue(events.indexOf("testContextCustomizer") < events.indexOf("beforeRefresh"));
            assertTrue(events.indexOf("applicationContextInitializer") < events.indexOf("beforeRefresh"));
            assertTrue(events.indexOf("beforeRefresh") < events.indexOf("beanFactoryGate"));
            assertTrue(events.indexOf("beanFactoryGate") < events.indexOf("delegateFactoryCalled"));
            assertTrue(events.indexOf("delegateFactoryCalled") < events.indexOf("dataSourceConstructed"));
            assertTrue(events.indexOf("dataSourceConstructed") < events.indexOf("initCallbackCalled"));
            assertTrue(events.indexOf("initCallbackCalled") < events.indexOf("runnerEntered"));
            assertThrows(SQLException.class, source::getConnection);
            assertThrows(SQLException.class, () -> source.getConnection("synthetic", "synthetic"));
            assertEquals(2, trace.count("getConnectionCalls"));
            assertEquals(0, trace.count("driverConnectCalls"));
            assertThrows(SQLException.class, () -> source.unwrap(DataSource.class));
            System.out.println("CONTROLLED_CONTEXT " + trace.summary() + " ORDER=" + events);
        } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
    }

    @Test void hikariTripwirePositiveControlReallyDetectsConnectionAttempts() {
        var trace = CountingDataSource.trace();
        CountingDataSource.tripwireTrace(trace);
        try (HikariDataSource hikari = new HikariDataSource()) {
            // Supplying our own DataSource avoids DriverManager discovery of real drivers.
            hikari.setDataSource(CountingDataSource.tripwireSource(trace));
            hikari.setMaximumPoolSize(1); hikari.setMinimumIdle(0);
            hikari.setConnectionTimeout(250); hikari.setValidationTimeout(250); hikari.setInitializationFailTimeout(1);
            Exception ex = assertThrows(Exception.class, hikari::getConnection);
            boolean tripwire = false;
            for (Throwable c = ex; c != null; c = c.getCause()) {
                if (c instanceof SQLException && "TRIPWIRE_INTENTIONALLY_BLOCKED".equals(c.getMessage())) { tripwire = true; }
            }
            assertTrue(tripwire);
            assertTrue(trace.count("driverConnectCalls") > 0);
            assertFalse(new CountingDataSource.TripwireDriver().acceptsURL(TestDatabaseGuard.URL));
            assertDoesNotThrow(() -> assertNull(new CountingDataSource.TripwireDriver().connect(TestDatabaseGuard.URL, new java.util.Properties())));
            System.out.println("TRIPWIRE_POSITIVE_CONTROL " + trace.summary());
        } finally { CountingDataSource.tripwireTrace(null); }
    }

    @Test void systemPropertyOverrideIsObservedByTheActualBootLoader() {
        String key = "spring.datasource.url", previous = System.getProperty(key);
        try { System.setProperty(key, FORMAL_URL); assertRejected(SystemOverride.class, "FORMAL_DATABASE"); }
        finally { if (previous == null) { System.clearProperty(key); } else { System.setProperty(key, previous); } }
    }

    @Test void environmentOverrideIsTestedInARealOfflineChildJvm() throws Exception {
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
        ProcessBuilder builder = new ProcessBuilder(javaExecutable, "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                EnvironmentProcess.class.getName());
        builder.environment().keySet().removeIf(k -> k.startsWith("DB_") || k.startsWith("TEST_DB_") || k.startsWith("SPRING_"));
        builder.environment().put("SPRING_DATASOURCE_URL", FORMAL_URL);
        builder.redirectErrorStream(true);
        Process child = builder.start();
        var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try { return new String(child.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
            catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        });
        if (!child.waitFor(30, TimeUnit.SECONDS)) { child.destroyForcibly(); fail("offline environment probe timed out"); }
        String text = output.get(5, TimeUnit.SECONDS);
        assertEquals(0, child.exitValue(), "child lifecycle probe failed");
        assertTrue(text.contains("ENVIRONMENT_REJECTION_CONFIRMED"));
        System.out.println("ENVIRONMENT_CHILD " + text.lines().filter(l -> l.startsWith("LIFECYCLE_REJECT")
                || l.startsWith("ENVIRONMENT_REJECTION_CONFIRMED")).reduce("", (a, b) -> a + b + " "));
    }

    public static final class EnvironmentProcess {
        public static void main(String[] args) {
            CountingDataSource.reset();
            assertRejected(EnvironmentOverride.class, "FORMAL_DATABASE");
            System.out.println("ENVIRONMENT_REJECTION_CONFIRMED");
        }
    }

    @Test void existingDefaultDevContextContainsNoDataSourceOrSyntheticFactory() throws ClassNotFoundException {
        TestContextManager manager = new TestContextManager(Class.forName("com.dormitory.FoundationTest"));
        try {
            var context = manager.getTestContext().getApplicationContext();
            assertTrue(context.getBeansOfType(DataSource.class).isEmpty());
            assertTrue(context.getBeansOfType(GuardedTestDataSourceConfiguration.class).isEmpty());
            assertFalse(context.containsBean("currentUser"));
            assertFalse(context.containsBean("syntheticLifecycleRunner"));
            assertEquals(0, CountingDataSource.trace().count("delegateFactoryCalled"));
            assertEquals(0, CountingDataSource.trace().count("getConnectionCalls"));
        } finally { manager.getTestContext().markApplicationContextDirty(HierarchyMode.EXHAUSTIVE); }
    }

    // 1A-R: inputs use the original two approved source classes, so definition tests below
    // actually reach their registration gates instead of UNAPPROVED_CONFIGURATION.
    static class BoundaryCase extends SyntheticCase { }
    @TestPropertySource(properties = "context.initializer.classes=com.dormitory.foundation.GuardBootstrapLifecycleTest$UnreviewedInitializer")
    static class InitializerPropertyCase extends SyntheticCase { }
    @SpringBootTest(classes = {DormitoryApplication.class, GuardedTestDataSourceConfiguration.class},
            webEnvironment = SpringBootTest.WebEnvironment.NONE,
            properties = "context.initializer.classes=com.dormitory.foundation.GuardBootstrapLifecycleTest$UnreviewedInitializer")
    static class BootInitializerPropertyCase extends SyntheticCase { }
    @TestPropertySource(properties = "smds.synthetic.case=initializer-system") static class SystemInitializerCase extends SyntheticCase { }
    @TestPropertySource(properties = "smds.synthetic.case=initializer-env") static class EnvironmentInitializerCase extends SyntheticCase { }

    @Test void initializerPropertyRejectedBeforeInitializerExecution() {
        assertRejected(InitializerPropertyCase.class, "INITIALIZER_PROPERTY_NOT_ADMITTED");
        printRevisionEvidence("initializer-property", "INITIALIZER_PROPERTY_NOT_ADMITTED");
    }
    @Test void bootPropertyCannotInjectInitializer() {
        assertRejected(BootInitializerPropertyCase.class, "INITIALIZER_PROPERTY_NOT_ADMITTED");
        printRevisionEvidence("initializer-boot-property", "INITIALIZER_PROPERTY_NOT_ADMITTED");
    }
    @Test void systemPropertyCannotInjectInitializer() {
        String key = "context.initializer.classes", previous = System.getProperty(key);
        try {
            System.setProperty(key, UnreviewedInitializer.class.getName());
            assertRejected(SystemInitializerCase.class, "INITIALIZER_PROPERTY_NOT_ADMITTED");
            printRevisionEvidence("initializer-system-property", "INITIALIZER_PROPERTY_NOT_ADMITTED");
        } finally { if (previous == null) { System.clearProperty(key); } else { System.setProperty(key, previous); } }
    }

    @Test void applicationInitializersAddedBeforeBootConfigureAreAudited() throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app -> app.addInitializers(new UnreviewedInitializer()), env -> { }, ctx -> { })) {
            assertRejected(BoundaryCase.class, "UNAPPROVED_APPLICATION_INITIALIZER");
            printRevisionEvidence("initializer-application-list", "UNAPPROVED_APPLICATION_INITIALIZER");
        }
    }
    @Test void applicationInitializerAddedAfterLoaderListAssemblyIsAuditedAgain() throws Exception {
        var app = new java.util.concurrent.atomic.AtomicReference<org.springframework.boot.SpringApplication>();
        try (var scope = IsolatedTestBootstrap.probes(app::set,
                env -> app.get().addInitializers(new UnreviewedInitializer()), ctx -> { })) {
            assertRejected(BoundaryCase.class, "UNAPPROVED_APPLICATION_INITIALIZER");
            assertEquals(1, CountingDataSource.trace().count("initializerListGate"));
            printRevisionEvidence("initializer-final-application-list", "UNAPPROVED_APPLICATION_INITIALIZER");
        }
    }

    @Test void environmentCannotInjectInitializerInActualChildBootProcess() throws Exception {
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                InitializerEnvironmentProcess.class.getName());
        builder.environment().keySet().removeIf(k -> k.startsWith("DB_") || k.startsWith("TEST_DB_")
                || k.startsWith("SPRING_") || k.startsWith("CONTEXT_"));
        builder.environment().put("CONTEXT_INITIALIZER_CLASSES", UnreviewedInitializer.class.getName());
        builder.redirectErrorStream(true);
        Process child = builder.start();
        var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try { return new String(child.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
            catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        });
        if (!child.waitFor(30, TimeUnit.SECONDS)) { child.destroyForcibly(); fail("initializer environment probe timed out"); }
        String text = output.get(5, TimeUnit.SECONDS);
        assertEquals(0, child.exitValue(), "initializer environment child failed");
        assertTrue(text.contains("INITIALIZER_ENVIRONMENT_CONFIRMED"));
        System.out.println(text.lines().filter(l -> l.startsWith("R_REJECT ")).reduce("", (a, b) -> a + b));
    }
    public static final class InitializerEnvironmentProcess {
        public static void main(String[] args) {
            CountingDataSource.reset();
            assertRejected(EnvironmentInitializerCase.class, "INITIALIZER_PROPERTY_NOT_ADMITTED");
            printRevisionEvidence("initializer-environment", "INITIALIZER_PROPERTY_NOT_ADMITTED");
            System.out.println("INITIALIZER_ENVIRONMENT_CONFIRMED");
        }
    }

    static Stream<Arguments> opaqueLifecycleValues() {
        return Stream.of(
            Arguments.of("spring.datasource.url", FORMAL_URL),
            Arguments.of("spring.datasource.jndi-name", "unapproved-jndi"),
            Arguments.of("spring.datasource.hikari.jdbc-url", FORMAL_URL),
            Arguments.of("TEST_DB_NAME", "dormitory_management"),
            Arguments.of("TEST_DB_HOST", "other.invalid"),
            Arguments.of("TEST_DB_PASSWORD", "opaque-synthetic-value"),
            Arguments.of("spring.sql.init.mode", "always"),
            Arguments.of("unrelated.flag", "unknown-source"));
    }
    @ParameterizedTest(name = "nonEnumerable TestContext source {index}: {0}") @MethodSource("opaqueLifecycleValues")
    void nonEnumerableSourceRejectedInsideActualBootLifecycle(String key, String value) throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app -> { }, env -> {
            env.getPropertySources().addFirst(new org.springframework.core.env.PropertySource<String>("opaque-test-source", value) {
                @Override public Object getProperty(String name) { return name.equals(key) ? getSource() : null; }
            });
            assertEquals(value, env.getProperty(key));
            CountingDataSource.trace().event("opaqueSourceProbeApplied");
        }, ctx -> { })) {
            assertRejected(BoundaryCase.class, "UNAPPROVED_NON_ENUMERABLE_SOURCE");
            assertEquals(1, CountingDataSource.trace().count("opaqueSourceProbeApplied"));
            printRevisionEvidence("opaque-source:" + key, "UNAPPROVED_NON_ENUMERABLE_SOURCE");
        }
    }

    public static class ForeignRegistryProcessor implements BeanDefinitionRegistryPostProcessor, PriorityOrdered {
        public ForeignRegistryProcessor() { CountingDataSource.trace().event("maliciousProcessorConstructed"); }
        @Override public int getOrder() { return HIGHEST_PRECEDENCE; }
        @Override public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
            CountingDataSource.trace().event("maliciousProcessorExecuted");
        }
        @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
            CountingDataSource.trace().event("maliciousProcessorExecuted");
        }
    }
    public static class ForeignFactoryProcessor implements BeanFactoryPostProcessor {
        public ForeignFactoryProcessor() { CountingDataSource.trace().event("maliciousProcessorConstructed"); }
        @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
            CountingDataSource.trace().event("maliciousProcessorExecuted");
        }
    }
    public static class ForeignFactory implements FactoryBean<DataSource> {
        public ForeignFactory() { CountingDataSource.trace().event("maliciousFactoryConstructed"); }
        @Override public DataSource getObject() {
            CountingDataSource.trace().event("maliciousFactoryExecuted");
            return new CountingDataSource(CountingDataSource.trace());
        }
        @Override public Class<?> getObjectType() {
            CountingDataSource.trace().event("maliciousFactoryTypeQueried"); return DataSource.class;
        }
    }
    public static class ForeignRegistrar implements DynamicPropertyRegistrar {
        public ForeignRegistrar() { CountingDataSource.trace().event("maliciousRegistrarConstructed"); }
        @Override public void accept(DynamicPropertyRegistry registry) {
            CountingDataSource.trace().event("maliciousRegistrarExecuted"); registry.add("spring.datasource.url", () -> FORMAL_URL);
        }
    }
    public static class ForeignDataSource extends CountingDataSource {
        public ForeignDataSource() { super(CountingDataSource.trace()); }
    }
    static Stream<Arguments> capabilityDefinitions() {
        return Stream.of(
                Arguments.of(ForeignRegistryProcessor.class, "UNAPPROVED_REGISTRY_PROCESSOR_DEFINITION"),
                Arguments.of(ForeignFactoryProcessor.class, "UNAPPROVED_FACTORY_PROCESSOR_DEFINITION"),
                Arguments.of(ForeignFactory.class, "FACTORY_BEAN_DEFINITION_NOT_ADMITTED"),
                Arguments.of(ForeignRegistrar.class, "DYNAMIC_REGISTRAR_DEFINITION_NOT_ADMITTED"),
                Arguments.of(ForeignDataSource.class, "DATASOURCE_DEFINITION_NOT_ADMITTED"));
    }
    @ParameterizedTest(name = "CCPP registration boundary {index}: {0}") @MethodSource("capabilityDefinitions")
    void rejectedAtRealConfigurationParsingRegistrationBeforeConstruction(Class<?> type, String reason) throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app -> { }, env -> { }, ctx -> { }, registry -> {
            CountingDataSource.trace().event("capabilityRegistrationAttempted");
            registry.registerBeanDefinition("unapprovedCapability", new RootBeanDefinition(type));
        })) {
            assertRejected(BoundaryCase.class, reason);
            var trace = CountingDataSource.trace();
            assertEquals(1, trace.count("configurationParsingHook"));
            assertEquals(1, trace.count("capabilityRegistrationAttempted"));
            assertEquals(0, trace.count("beanFactoryGate"), "ordinary BFPP would be too late");
            for (String event : List.of("maliciousProcessorConstructed", "maliciousFactoryConstructed",
                    "maliciousRegistrarConstructed", "maliciousFactoryTypeQueried")) { assertEquals(0, trace.count(event), event); }
            printRevisionEvidence("configuration-parser:" + type.getSimpleName(), reason);
        }
    }

    static Stream<Arguments> programmaticProcessors() {
        return Stream.of(Arguments.of(true, "UNAPPROVED_PROGRAMMATIC_REGISTRY_PROCESSOR"),
                Arguments.of(false, "UNAPPROVED_PROGRAMMATIC_FACTORY_PROCESSOR"));
    }
    @ParameterizedTest @MethodSource("programmaticProcessors")
    void programmaticProcessorRejectedBeforeItsCallback(boolean registry, String reason) throws Exception {
        try (var scope = IsolatedTestBootstrap.probes(app -> { }, env -> { }, context -> {
            context.addBeanFactoryPostProcessor(registry ? new ForeignRegistryProcessor() : new ForeignFactoryProcessor());
        })) {
            assertRejected(BoundaryCase.class, reason);
            assertEquals(0, CountingDataSource.trace().count("maliciousProcessorExecuted"));
            printRevisionEvidence("programmatic-processor:" + registry, reason);
        }
    }

    @Test void actualSpringOrderingCalibrationShowsRegistryProcessorPrecedesOrdinaryFactoryProcessor() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.addBeanFactoryPostProcessor(factory -> CountingDataSource.trace().event("calibrationRegularFactoryProcessor"));
            context.addBeanFactoryPostProcessor(new BeanDefinitionRegistryPostProcessor() {
                @Override public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
                    CountingDataSource.trace().event("calibrationRegistryProcessor");
                }
                @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
                    CountingDataSource.trace().event("calibrationRegistryFactoryCallback");
                }
            });
            context.refresh();
            List<String> events = CountingDataSource.trace().events();
            assertTrue(events.indexOf("calibrationRegistryProcessor") < events.indexOf("calibrationRegistryFactoryCallback"));
            assertTrue(events.indexOf("calibrationRegistryFactoryCallback") < events.indexOf("calibrationRegularFactoryProcessor"));
            assertTrue(context.getBeansOfType(DataSource.class).isEmpty());
            System.out.println("R_ORDERING_CALIBRATION " + events);
        }
    }

    private static void printRevisionEvidence(String name, String expected) {
        var trace = CountingDataSource.trace();
        assertEquals(expected, trace.rejection());
        assertEquals(0, trace.count("unreviewedInitializerCalled"));
        assertEquals(0, trace.count("maliciousProcessorExecuted"));
        assertEquals(0, trace.count("maliciousFactoryExecuted"));
        assertEquals(0, trace.count("maliciousRegistrarExecuted"));
        System.out.println("R_REJECT " + name + " expected=" + expected + " actual=" + trace.rejection()
                + " initializerExecuted=" + trace.count("unreviewedInitializerCalled")
                + " maliciousProcessorExecuted=" + trace.count("maliciousProcessorExecuted")
                + " maliciousFactoryExecuted=" + trace.count("maliciousFactoryExecuted")
                + " maliciousRegistrarExecuted=" + trace.count("maliciousRegistrarExecuted")
                + " configurationParsingHook=" + trace.count("configurationParsingHook") + " " + trace.summary());
    }
}

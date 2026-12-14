package com.dormitory.foundation.support;

import java.util.List;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

/** Additive registration: framework factories are still loaded from their own jars. */
public final class IsolatedTestContextCustomizerFactory implements ContextCustomizerFactory {
    @Override public ContextCustomizer createContextCustomizer(Class<?> testClass,
            List<ContextConfigurationAttributes> attributes) { return new Marker(IsolatedTestBootstrap.probeKey()); }

    public static final class Marker implements ContextCustomizer {
        private final Object probeKey;
        private Marker(Object probeKey) { this.probeKey = probeKey; }
        @Override public void customizeContext(ConfigurableApplicationContext context, MergedContextConfiguration config) {
            CountingDataSource.trace().event("testContextCustomizer");
            checkEntry(context);
            IsolatedTestBootstrap.customizerSeen();
            // Detect a later dynamic source selecting a forbidden profile on an ordinary loader.
            context.addBeanFactoryPostProcessor(new AdmissionPostProcessor(context));
        }
        private static void checkEntry(ConfigurableApplicationContext context) {
            boolean databaseMode = TestDatabaseEnvironmentPostProcessor.requiresAdmission(context.getEnvironment());
            if (java.util.Arrays.asList(context.getEnvironment().getActiveProfiles()).contains("test-it")
                    && !IsolatedTestBootstrap.integrationAdmitted()) {
                TestDatabaseGuard.reject("UNCONTROLLED_INTEGRATION_CONTEXT");
            }
            if (databaseMode && !IsolatedTestBootstrap.admitted()) {
                CountingDataSource.trace().event("guardEntered");
                TestDatabaseGuard.reject("UNCONTROLLED_TEST_CONTEXT");
            }
        }
        @Override public boolean equals(Object other) {
            return other instanceof Marker marker && java.util.Objects.equals(probeKey, marker.probeKey);
        }
        @Override public int hashCode() { return 31 * Marker.class.hashCode() + java.util.Objects.hashCode(probeKey); }
    }

    public static final class AdmissionPostProcessor implements org.springframework.beans.factory.config.BeanFactoryPostProcessor {
        private final ConfigurableApplicationContext context;
        private AdmissionPostProcessor(ConfigurableApplicationContext context) { this.context = context; }
        @Override public void postProcessBeanFactory(org.springframework.beans.factory.config.ConfigurableListableBeanFactory factory) {
            Marker.checkEntry(context);
        }
    }
}

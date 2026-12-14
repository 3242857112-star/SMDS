package com.dormitory.foundation.support;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;

/** The only test factory. Never constructs Hikari/MySQL, even for a valid fictional target. */
@TestConfiguration(proxyBeanMethods = false)
@Profile("test")
@Import(IsolatedTestBootstrap.ParsingBoundaryProbe.class)
public class GuardedTestDataSourceConfiguration {
    @Bean public CountingDataSource guardedSyntheticDataSource(ConfigurableEnvironment environment) {
        var finalTarget = TestDatabaseGuard.validate(environment);
        if (!IsolatedTestBootstrap.approvedTarget().sameAs(finalTarget)) {
            TestDatabaseGuard.reject("FACTORY_TARGET_CHANGED");
        }
        CountingDataSource.Trace trace = CountingDataSource.trace();
        trace.event("delegateFactoryCalled");
        return new CountingDataSource(trace);
    }

    @Bean public ApplicationRunner syntheticLifecycleRunner() {
        CountingDataSource.Trace trace = CountingDataSource.trace();
        return args -> trace.event("runnerEntered");
    }
}

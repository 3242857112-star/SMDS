package com.dormitory.foundation.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;

@TestConfiguration(proxyBeanMethods = false)
@Profile("test-it")
@Import(IsolatedTestBootstrap.ParsingBoundaryProbe.class)
public class GuardedIntegrationDataSourceConfiguration {
    @Bean(destroyMethod = "close")
    public GuardedIntegrationDataSource guardedIntegrationDataSource(ConfigurableEnvironment env) {
        var permit = TestDatabaseGuard.validateIntegration(env);
        if (!IsolatedTestBootstrap.approvedIntegrationTarget().sameAs(permit)) {
            TestDatabaseGuard.reject("INTEGRATION_FACTORY_TARGET_CHANGED");
        }
        CountingDataSource.trace().event("delegateFactoryCalled");
        return new GuardedIntegrationDataSource(env, permit);
    }
}

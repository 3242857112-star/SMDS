package com.dormitory.foundation.support;

import com.dormitory.DormitoryApplication;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@SpringBootTest(classes = {DormitoryApplication.class, GuardedIntegrationDataSourceConfiguration.class},
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test-it")
@ContextConfiguration(loader = IsolatedTestBootstrap.class)
public @interface IsolatedIntegrationDatabaseTest { }

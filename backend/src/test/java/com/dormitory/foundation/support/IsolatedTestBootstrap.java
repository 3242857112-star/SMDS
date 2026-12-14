package com.dormitory.foundation.support;

import com.dormitory.DormitoryApplication;
import java.util.Set;
import java.util.List;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.ApplicationContextFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.context.SpringBootContextLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.test.context.BootstrapWith;
import org.springframework.test.context.ContextCustomizerFactories;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.MergedContextConfiguration;
import org.springframework.test.context.bean.override.BeanOverride;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.type.AnnotationMetadata;

/** The sole admitted loader. No connection or real driver can be created here. */
public final class IsolatedTestBootstrap extends SpringBootContextLoader {
    private static final ThreadLocal<Invocation> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<Probes> PROBES = new ThreadLocal<>();
    private static final Set<String> FRAMEWORK_INITIALIZERS = Set.of(
            "org.springframework.boot.context.ConfigurationWarningsApplicationContextInitializer",
            "org.springframework.boot.context.ContextIdApplicationContextInitializer",
            "org.springframework.boot.io.ProtocolResolverApplicationContextInitializer",
            "org.springframework.boot.rsocket.context.RSocketPortInfoApplicationContextInitializer",
            "org.springframework.boot.web.context.ServerPortInfoApplicationContextInitializer",
            "org.springframework.boot.autoconfigure.SharedMetadataReaderFactoryContextInitializer",
            "org.springframework.boot.autoconfigure.logging.ConditionEvaluationReportLoggingListener",
            "org.springframework.boot.test.context.filter.ExcludeFilterApplicationContextInitializer");
    private static final Set<String> FRAMEWORK_PROCESSORS = Set.of(
            "org.springframework.boot.test.mock.mockito.MockitoPostProcessor",
            "org.springframework.context.event.EventListenerMethodProcessor",
            "org.springframework.context.annotation.ConfigurationClassPostProcessor",
            "org.springframework.context.support.PropertySourcesPlaceholderConfigurer",
            "org.springframework.boot.context.ConfigurationWarningsApplicationContextInitializer$ConfigurationWarningsPostProcessor",
            "org.springframework.boot.autoconfigure.SharedMetadataReaderFactoryContextInitializer$CachingMetadataReaderFactoryPostProcessor",
            "org.springframework.boot.SpringApplication$PropertySourceOrderingBeanFactoryPostProcessor",
            "org.springframework.boot.sql.init.dependency.DatabaseInitializationDependencyConfigurer$DependsOnDatabaseInitializationPostProcessor");
    private static final Set<String> FRAMEWORK_CUSTOMIZERS = Set.of(
            "org.springframework.boot.test.context.filter.ExcludeFilterContextCustomizer",
            "org.springframework.boot.test.json.DuplicateJsonObjectContextCustomizerFactory$DuplicateJsonObjectContextCustomizer",
            "org.springframework.boot.test.mock.mockito.MockitoContextCustomizer",
            "org.springframework.boot.test.web.client.TestRestTemplateContextCustomizer",
            "org.springframework.boot.test.web.reactor.netty.DisableReactorResourceFactoryGlobalResourcesContextCustomizerFactory$DisableReactorResourceFactoryGlobalResourcesContextCustomizerCustomizer",
            "org.springframework.boot.test.autoconfigure.OnFailureConditionReportContextCustomizerFactory$OnFailureConditionReportContextCustomizer",
            "org.springframework.boot.test.autoconfigure.actuate.observability.ObservabilityContextCustomizerFactory$DisableObservabilityContextCustomizer",
            "org.springframework.boot.test.autoconfigure.properties.PropertyMappingContextCustomizer",
            "org.springframework.boot.test.autoconfigure.web.servlet.WebDriverContextCustomizer",
            "org.springframework.boot.test.context.SpringBootTestAnnotation",
            "org.springframework.test.context.support.DynamicPropertiesContextCustomizer");

    private record CourseRun(SpringApplication app,CourseTarget.Permit permit) {}
    private static final ThreadLocal<CourseRun> COURSE = new ThreadLocal<>();
    static ConfigurableApplicationContext runCourse(SpringApplication app,CourseTarget.Permit p) {
        CourseTarget.check(!p.admin && COURSE.get()==null && !admitted());
        COURSE.set(new CourseRun(app,p));
        try { return app.run(); } finally { COURSE.remove(); }
    }
    static boolean courseAdmitted(SpringApplication app,org.springframework.core.env.ConfigurableEnvironment env) {
        var current=COURSE.get();
        if(current==null || current.app()!=app) return false;
        CourseTarget.spring(env,current.permit());
        return true;
    }

    public static boolean admitted() { return ACTIVE.get() != null; }
    /** Failure-injection seam only; all injected inputs still pass the same gates. */
    public static AutoCloseable probes(Consumer<SpringApplication> application,
            Consumer<ConfigurableEnvironment> environment, Consumer<ConfigurableApplicationContext> context) {
        return probes(application, environment, context, registry -> { });
    }
    public static AutoCloseable probes(Consumer<SpringApplication> application,
            Consumer<ConfigurableEnvironment> environment, Consumer<ConfigurableApplicationContext> context,
            Consumer<BeanDefinitionRegistry> duringParsing) {
        if (PROBES.get() != null) { throw new IllegalStateException("NESTED_REGRESSION_PROBE"); }
        PROBES.set(new Probes(application, environment, context, duringParsing, new Object()));
        return PROBES::remove;
    }
    private record Probes(Consumer<SpringApplication> application,
                          Consumer<ConfigurableEnvironment> environment, Consumer<ConfigurableApplicationContext> context,
                          Consumer<BeanDefinitionRegistry> duringParsing, Object cacheKey) { }
    public static Object probeKey() { return PROBES.get() == null ? null : PROBES.get().cacheKey(); }

    /** Executes inside ConfigurationClassPostProcessor, not in the ordinary factory gate. */
    public static final class ParsingBoundaryProbe implements ImportBeanDefinitionRegistrar {
        @Override public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            CountingDataSource.trace().event("configurationParsingHook");
            Probes probes = PROBES.get();
            if (probes != null) { probes.duringParsing().accept(registry); }
        }
    }
    public static void customizerSeen() {
        Invocation invocation = ACTIVE.get();
        if (invocation != null) { invocation.customizerSeen = true; }
    }
    public static TestDatabaseGuard.ApprovedTarget approvedTarget() {
        Invocation invocation = ACTIVE.get();
        if (invocation == null || invocation.target == null) { TestDatabaseGuard.reject("NO_TARGET_PERMIT"); }
        return invocation.target;
    }

    public static boolean integrationAdmitted() { return ACTIVE.get() != null && ACTIVE.get().integration; }

    public static IntegrationTargetPolicy.Permit approvedIntegrationTarget() {
        Invocation invocation = ACTIVE.get();
        if (invocation == null || !invocation.integration || invocation.integrationTarget == null) {
            TestDatabaseGuard.reject("NO_INTEGRATION_TARGET_PERMIT");
        }
        return invocation.integrationTarget;
    }

    @Override public ApplicationContext loadContext(MergedContextConfiguration config) throws Exception {
        if (ACTIVE.get() != null) { TestDatabaseGuard.reject("NESTED_TEST_CONTEXT"); }
        CountingDataSource.trace().event("guardEntered");
        auditEntry(config);
        Invocation invocation = new Invocation();
        invocation.integration = AnnotatedElementUtils.hasAnnotation(config.getTestClass(), IsolatedIntegrationDatabaseTest.class);
        ACTIVE.set(invocation);
        try { return super.loadContext(config); }
        finally { ACTIVE.remove(); }
    }

    private static void auditEntry(MergedContextConfiguration config) {
        if (config.getContextLoader().getClass() != IsolatedTestBootstrap.class
                || (!AnnotatedElementUtils.hasAnnotation(config.getTestClass(), IsolatedDatabaseTest.class)
                    && !AnnotatedElementUtils.hasAnnotation(config.getTestClass(), IsolatedIntegrationDatabaseTest.class))
                || config.getParent() != null || config.hasLocations()) {
            TestDatabaseGuard.reject("UNAPPROVED_TEST_ENTRY");
        }
        SpringBootTest boot = AnnotatedElementUtils.findMergedAnnotation(config.getTestClass(), SpringBootTest.class);
        if (boot == null || boot.webEnvironment() != SpringBootTest.WebEnvironment.NONE
                || boot.useMainMethod() != SpringBootTest.UseMainMethod.NEVER) {
            TestDatabaseGuard.reject("UNAPPROVED_BOOT_MODE");
        }
        BootstrapWith bootstrap = AnnotatedElementUtils.findMergedAnnotation(config.getTestClass(), BootstrapWith.class);
        if (bootstrap == null || !bootstrap.value().getName().equals(
                "org.springframework.boot.test.context.SpringBootTestContextBootstrapper")) {
            TestDatabaseGuard.reject("UNAPPROVED_BOOTSTRAPPER");
        }
        if (!config.getContextInitializerClasses().isEmpty()) { TestDatabaseGuard.reject("UNAPPROVED_INITIALIZER"); }
        if (AnnotatedElementUtils.hasAnnotation(config.getTestClass(), ContextCustomizerFactories.class)) {
            TestDatabaseGuard.reject("CUSTOMIZER_FACTORY_OVERRIDE");
        }
        for (Class<?> type = config.getTestClass(); type != Object.class && type != null; type = type.getSuperclass()) {
            for (var annotation : type.getDeclaredAnnotations()) { auditOverrideAnnotation(annotation.annotationType()); }
            for (var field : type.getDeclaredFields()) {
                for (var annotation : field.getDeclaredAnnotations()) { auditOverrideAnnotation(annotation.annotationType()); }
            }
        }
        boolean integration = AnnotatedElementUtils.hasAnnotation(config.getTestClass(), IsolatedIntegrationDatabaseTest.class);
        if (integration && AnnotatedElementUtils.hasAnnotation(config.getTestClass(), IsolatedDatabaseTest.class)) {
            TestDatabaseGuard.reject("MIXED_TEST_ENTRY");
        }
        Set<Class<?>> permitted = Set.of(DormitoryApplication.class,
                integration ? GuardedIntegrationDataSourceConfiguration.class : GuardedTestDataSourceConfiguration.class);
        if (!Set.of(config.getClasses()).equals(permitted)) { TestDatabaseGuard.reject("UNAPPROVED_CONFIGURATION"); }
        for (var customizer : config.getContextCustomizers()) {
            if (!(customizer instanceof IsolatedTestContextCustomizerFactory.Marker)
                    && !FRAMEWORK_CUSTOMIZERS.contains(customizer.getClass().getName())) {
                TestDatabaseGuard.reject("UNAPPROVED_CONTEXT_CUSTOMIZER");
            }
        }
    }

    private static void auditOverrideAnnotation(Class<? extends java.lang.annotation.Annotation> annotation) {
        String name = annotation.getName();
        if (AnnotatedElementUtils.hasAnnotation(annotation, BeanOverride.class)
                || name.startsWith("org.springframework.boot.test.mock.mockito.MockBean")
                || name.startsWith("org.springframework.boot.test.mock.mockito.SpyBean")) {
            TestDatabaseGuard.reject("TEST_BEAN_OVERRIDE_NOT_ADMITTED");
        }
    }

    @Override protected ApplicationContextFactory getApplicationContextFactory(MergedContextConfiguration config) {
        return type -> {
            if (type != WebApplicationType.NONE) { TestDatabaseGuard.reject("UNAPPROVED_CONTEXT_TYPE"); }
            return new GuardedContext();
        };
    }

    @Override protected SpringApplication getSpringApplication() {
        // Validate factory names without first instantiating unknown factory initializers.
        for (String name : SpringFactoriesLoader.loadFactoryNames(ApplicationContextInitializer.class, getClass().getClassLoader())) {
            if (!FRAMEWORK_INITIALIZERS.contains(name)) { TestDatabaseGuard.reject("INITIALIZER_FACTORY_NOT_ADMITTED"); }
        }
        SpringApplication application = new GuardedSpringApplication();
        Probes probes = PROBES.get();
        if (probes != null) { probes.application().accept(application); }
        return application;
    }

    @Override protected List<ApplicationContextInitializer<?>> getInitializers(
            MergedContextConfiguration config, SpringApplication application) {
        List<ApplicationContextInitializer<?>> initializers = super.getInitializers(config, application);
        auditInitializers(initializers);
        initializers.add(new LifecycleInitializer());
        return initializers;
    }

    private static void auditInitializers(Iterable<? extends ApplicationContextInitializer<?>> initializers) {
        for (var initializer : initializers) {
            String type = initializer.getClass().getName();
            CountingDataSource.trace().event("initializerType:" + type);
            if (!FRAMEWORK_INITIALIZERS.contains(type) && initializer.getClass() != LifecycleInitializer.class
                    && !type.equals("org.springframework.boot.test.context.SpringBootContextLoader$ContextCustomizerAdapter")) {
                TestDatabaseGuard.reject("UNAPPROVED_APPLICATION_INITIALIZER");
            }
        }
    }

    private static final class LifecycleInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            CountingDataSource.trace().event("applicationContextInitializer");
        }
    }

    private static final class GuardedSpringApplication extends SpringApplication {
        @Override protected void applyInitializers(ConfigurableApplicationContext context) {
            Probes probes = PROBES.get();
            if (probes != null) { probes.environment().accept(context.getEnvironment()); }
            CountingDataSource.trace().event("initializerListGate");
            TestDatabaseGuard.auditPropertySources(context.getEnvironment());
            TestDatabaseGuard.auditStartupProperties(context.getEnvironment());
            auditInitializers(getInitializers());
            super.applyInitializers(context);
        }
    }

    private static final class Invocation {
        boolean customizerSeen;
        boolean integration;
        TestDatabaseGuard.ApprovedTarget target;
        IntegrationTargetPolicy.Permit integrationTarget;
    }

    private static final class GuardedContext extends AnnotationConfigApplicationContext {
        private GuardedContext() { super(new GuardedBeanFactory()); }
        @Override public void addBeanFactoryPostProcessor(BeanFactoryPostProcessor processor) {
            auditProcessor(processor.getClass(), true);
            super.addBeanFactoryPostProcessor(processor);
        }
        @Override public void refresh() {
            CountingDataSource.trace().event("beforeRefresh");
            Probes probes = PROBES.get();
            if (probes != null) { probes.context().accept(this); }
            Invocation invocation = ACTIVE.get();
            if (invocation == null || !invocation.customizerSeen) { TestDatabaseGuard.reject("MISSING_AUTOMATIC_REGISTRATION"); }
            if (invocation.integration) { invocation.integrationTarget = TestDatabaseGuard.validateIntegration(getEnvironment()); }
            else { invocation.target = TestDatabaseGuard.validate(getEnvironment()); }
            // Runs after configuration parsing, but before ordinary singletons are created.
            addBeanFactoryPostProcessor(new GuardPostProcessor(this, invocation));
            super.refresh();
        }
    }

    private static final class GuardPostProcessor implements BeanFactoryPostProcessor {
        private final GuardedContext context;
        private final Invocation invocation;
        private GuardPostProcessor(GuardedContext context, Invocation invocation) { this.context = context; this.invocation = invocation; }
        @Override public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
            CountingDataSource.trace().event("beanFactoryGate");
            if (invocation.integration) {
                if (!invocation.integrationTarget.sameAs(TestDatabaseGuard.validateIntegration(context.getEnvironment()))) {
                    TestDatabaseGuard.reject("LATE_INTEGRATION_TARGET_CHANGE");
                }
            } else if (!invocation.target.sameAs(TestDatabaseGuard.validate(context.getEnvironment()))) {
                TestDatabaseGuard.reject("LATE_TARGET_CHANGE");
            }
            auditDefinitions(factory);
        }
    }

    private static void auditProcessor(Class<?> type, boolean programmatic) {
        if (!BeanFactoryPostProcessor.class.isAssignableFrom(type)) { return; }
        if (FRAMEWORK_PROCESSORS.contains(type.getName()) || type == GuardPostProcessor.class
                || type == IsolatedTestContextCustomizerFactory.AdmissionPostProcessor.class) { return; }
        CountingDataSource.trace().event("processorRejectedType:" + type.getName());
        System.out.println("PROCESSOR_DENIED type=" + type.getName());
        if (BeanDefinitionRegistryPostProcessor.class.isAssignableFrom(type)) {
            TestDatabaseGuard.reject(programmatic ? "UNAPPROVED_PROGRAMMATIC_REGISTRY_PROCESSOR" : "UNAPPROVED_REGISTRY_PROCESSOR_DEFINITION");
        }
        if (BeanFactoryPostProcessor.class.isAssignableFrom(type)) {
            TestDatabaseGuard.reject(programmatic ? "UNAPPROVED_PROGRAMMATIC_FACTORY_PROCESSOR" : "UNAPPROVED_FACTORY_PROCESSOR_DEFINITION");
        }
    }

    /** Audit metadata at registration, before PostProcessorRegistrationDelegate can getBean(). */
    private static final class GuardedBeanFactory extends DefaultListableBeanFactory {
        @Override public void registerBeanDefinition(String name, BeanDefinition definition) {
            CountingDataSource.trace().event("beanDefinitionAudit");
            Class<?> type = definitionType(definition);
            boolean metadataFactory = "org.springframework.boot.autoconfigure.internalCachingMetadataReaderFactory".equals(name)
                    && type != null && type.getName().equals("org.springframework.boot.autoconfigure.SharedMetadataReaderFactoryContextInitializer$SharedMetadataReaderFactoryBean");
            if (definition instanceof AbstractBeanDefinition raw && raw.getInstanceSupplier() != null) {
                Class<?> supplier = raw.getInstanceSupplier().getClass();
                if (!metadataFactory || !supplier.isHidden() || !supplier.getNestHost().getName().equals(
                        "org.springframework.boot.autoconfigure.SharedMetadataReaderFactoryContextInitializer")) {
                    System.out.println("SUPPLIER_DENIED name=" + name + " supplier=" + supplier.getName());
                    TestDatabaseGuard.reject("INSTANCE_SUPPLIER_NOT_ADMITTED");
                }
            }
            if (type == null) { TestDatabaseGuard.reject("UNRESOLVED_BEAN_DEFINITION"); }
            boolean bootstrapAlias = type == BeanFactoryPostProcessor.class
                    && definition instanceof AnnotatedBeanDefinition a
                    && ((name.equals("bootstrapExecutorAliasPostProcessor")
                    && name.equals(definition.getFactoryMethodName())
                    && a.getMetadata().getClassName().equals("org.springframework.boot.autoconfigure.task.TaskExecutorConfigurations$BootstrapExecutorConfiguration"))
                    || (name.equals("forceAutoProxyCreatorToUseClassProxying")
                    && name.equals(definition.getFactoryMethodName())
                    && a.getMetadata().getClassName().equals("org.springframework.boot.autoconfigure.aop.AopAutoConfiguration$ClassProxyingConfiguration")));
            if (!bootstrapAlias) {
                if (type == BeanFactoryPostProcessor.class) {
                    System.out.println("ABSTRACT_PROCESSOR name=" + name + " owner=" +
                            (definition instanceof AnnotatedBeanDefinition a ? a.getMetadata().getClassName() : definition.getBeanClassName())
                            + " method=" + definition.getFactoryMethodName());
                }
                auditProcessor(type, false);
            }
            if (FactoryBean.class.isAssignableFrom(type) && !approvedFrameworkFactory(name, type)) { TestDatabaseGuard.reject("FACTORY_BEAN_DEFINITION_NOT_ADMITTED"); }
            if (DynamicPropertyRegistrar.class.isAssignableFrom(type)) { TestDatabaseGuard.reject("DYNAMIC_REGISTRAR_DEFINITION_NOT_ADMITTED"); }
            if (DataSource.class.isAssignableFrom(type)) {
                boolean own = !integrationAdmitted() && "guardedSyntheticDataSource".equals(name)
                        && type == CountingDataSource.class
                        && "guardedSyntheticDataSource".equals(definition.getFactoryMethodName())
                        && definition instanceof AnnotatedBeanDefinition annotated
                        && annotated.getMetadata().getClassName().equals(GuardedTestDataSourceConfiguration.class.getName());
                own |= integrationAdmitted() && "guardedIntegrationDataSource".equals(name)
                        && type == GuardedIntegrationDataSource.class
                        && "guardedIntegrationDataSource".equals(definition.getFactoryMethodName())
                        && definition instanceof AnnotatedBeanDefinition annotated
                        && annotated.getMetadata().getClassName().equals(GuardedIntegrationDataSourceConfiguration.class.getName());
                if (!own) { TestDatabaseGuard.reject("DATASOURCE_DEFINITION_NOT_ADMITTED"); }
            }
            super.registerBeanDefinition(name, definition);
        }

        @Override public void registerSingleton(String name, Object object) {
            if (object instanceof BeanFactoryPostProcessor) { auditProcessor(object.getClass(), true); }
            if ((object instanceof FactoryBean<?> && !approvedFrameworkFactory(name, object.getClass()))
                    || object instanceof DynamicPropertyRegistrar || object instanceof DataSource) {
                TestDatabaseGuard.reject("MANUAL_CAPABILITY_SINGLETON_NOT_ADMITTED");
            }
            super.registerSingleton(name, object);
        }
    }

    private static boolean approvedFrameworkFactory(String name, Class<?> type) {
        return (name.equals("org.springframework.boot.autoconfigure.internalCachingMetadataReaderFactory")
                && type.getName().equals("org.springframework.boot.autoconfigure.SharedMetadataReaderFactoryContextInitializer$SharedMetadataReaderFactoryBean"))
                || (name.equals("org.springframework.boot.context.internalConfigurationPropertiesBinder")
                && type.getName().equals("org.springframework.boot.context.properties.ConfigurationPropertiesBinder$ConfigurationPropertiesBinderFactory"));
    }

    private static Class<?> definitionType(BeanDefinition definition) {
        String name = null;
        if (definition instanceof AnnotatedBeanDefinition annotated && annotated.getFactoryMethodMetadata() != null) {
            name = annotated.getFactoryMethodMetadata().getReturnTypeName();
        } else if (definition instanceof AbstractBeanDefinition abstractDefinition && abstractDefinition.hasBeanClass()) {
            return abstractDefinition.getBeanClass();
        } else { name = definition.getBeanClassName(); }
        if (name == null) { return definition.getResolvableType().resolve(); }
        try { return Class.forName(name, false, IsolatedTestBootstrap.class.getClassLoader()); }
        catch (ClassNotFoundException ex) { TestDatabaseGuard.reject("UNRESOLVED_BEAN_TYPE"); return null; }
    }

    private static void auditDefinitions(ConfigurableListableBeanFactory factory) {
        if (factory.getBeanNamesForType(DynamicPropertyRegistrar.class, true, false).length != 0) {
            TestDatabaseGuard.reject("DYNAMIC_REGISTRAR_NOT_ADMITTED");
        }
        String[] dataSources = factory.getBeanNamesForType(DataSource.class, true, false);
        String approvedName = integrationAdmitted() ? "guardedIntegrationDataSource" : "guardedSyntheticDataSource";
        if (dataSources.length != 1 || !approvedName.equals(dataSources[0])) {
            TestDatabaseGuard.reject("UNAPPROVED_DATASOURCE_DEFINITION");
        }
        var definition = factory.getBeanDefinition(approvedName);
        if (!approvedName.equals(definition.getFactoryMethodName())) {
            TestDatabaseGuard.reject("DATASOURCE_FACTORY_REPLACED");
        }
        for (String name : factory.getBeanDefinitionNames()) {
            Class<?> type = factory.getType(name, false);
            if (type != null && FactoryBean.class.isAssignableFrom(type)
                    && !type.getName().startsWith("org.springframework.")) {
                TestDatabaseGuard.reject("CUSTOM_FACTORY_BEAN_NOT_ADMITTED");
            }
        }
    }
}

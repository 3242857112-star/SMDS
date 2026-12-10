package com.dormitory.foundation.it;

import com.dormitory.foundation.support.*;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

/** Offline verification of the future real path. No pool is constructed in these tests. */
class RealPreparationIT {
    private final Map<String,String> saved = new HashMap<>();
    @BeforeAll static void onlyA() { assertEquals("A", System.getProperty("smds.it.phase")); }
    @BeforeEach void before() {
        CountingDataSource.reset();
        for (String key : List.of("smds.it.phase", "smds.it.enabled", "smds.it.real-authorized")) { saved.put(key, System.getProperty(key)); }
    }
    @AfterEach void after(TestInfo info) {
        saved.forEach((k,v) -> { if (v == null) { System.clearProperty(k); } else { System.setProperty(k,v); } });
        var t = CountingDataSource.trace();
        assertEquals(0,t.count("realPoolConstructed")); assertEquals(0,t.count("driverConnectCalls"));
        assertEquals(0,t.count("realConnectionOpened"));
        System.out.println("REAL_PREPARATION " + info.getDisplayName() + " pool=0 driver=0 connection=0");
    }
    private static MockEnvironment environment(String stage) {
        MockEnvironment e = new MockEnvironment(); e.setActiveProfiles("test-it");
        Map<String,String> values = Map.ofEntries(
                Map.entry("TEST_DB_HOST", IntegrationTargetPolicy.HOST), Map.entry("TEST_DB_PORT", IntegrationTargetPolicy.PORT),
                Map.entry("TEST_DB_NAME", IntegrationTargetPolicy.NAME), Map.entry("TEST_DB_USERNAME", stage.equals("B") ? IntegrationTargetPolicy.USER_B : IntegrationTargetPolicy.USER_C),
                Map.entry("TEST_DB_PASSWORD", "unit-only-generated-placeholder-never-used-to-connect"),
                Map.entry("TEST_DB_RUN_ID", "18cc9c47-58ca-4909-b667-f63907b748df"),
                Map.entry("TEST_DB_APPROVAL_ID", RealDatabaseAuthorization.REQUEST_ID),
                Map.entry("smds.it.jdbc-url", IntegrationTargetPolicy.URL), Map.entry("smds.it.account-stage",stage),
                Map.entry("smds.it.phase",stage), Map.entry("smds.it.enabled","true"), Map.entry("spring.sql.init.mode","never"),
                Map.entry("spring.flyway.enabled","false"), Map.entry("spring.liquibase.enabled","false"),
                Map.entry("spring.autoconfigure.exclude",String.join(",",TestDatabaseGuard.EXCLUSIONS)));
        values.forEach(e::withProperty); return e;
    }
    private static IntegrationTargetPolicy.Permit permit(String stage) {
        System.setProperty("smds.it.phase",stage); System.setProperty("smds.it.enabled","true");
        System.setProperty("smds.it.real-authorized","true");
        return TestDatabaseGuard.validateIntegration(environment(stage));
    }
    private static final ThreadLocal<MockEnvironment> CONTEXT_FIXTURE = new ThreadLocal<>();
    @IsolatedIntegrationDatabaseTest
    static class ApprovedRealFixture {
        @org.springframework.test.context.DynamicPropertySource
        static void properties(org.springframework.test.context.DynamicPropertyRegistry registry) {
            var env=CONTEXT_FIXTURE.get();
            for(var source:env.getPropertySources()) {
                if(source instanceof org.springframework.core.env.EnumerablePropertySource<?> enumerable) {
                    for(String key:enumerable.getPropertyNames()) {registry.add(key,()->env.getProperty(key));}
                }
            }
        }
    }
    @ParameterizedTest @ValueSource(strings={"B","C"}) void futureRealContextAndTransactionManagerAreLazy(String stage)throws Exception {
        permit(stage);CONTEXT_FIXTURE.set(environment(stage));
        try(var scope=IsolatedTestBootstrap.probes(app->{},env->{},ctx->{})) {
            var manager=new org.springframework.test.context.TestContextManager(ApprovedRealFixture.class);
            try{
                var context=(org.springframework.context.ConfigurableApplicationContext)manager.getTestContext().getApplicationContext();
                var source=context.getBean(GuardedIntegrationDataSource.class);
                assertEquals(0,source.poolState().total());
                var managers=context.getBeansOfType(org.springframework.transaction.PlatformTransactionManager.class);
                assertEquals(1,managers.size());
                assertSame(source,((org.springframework.jdbc.datasource.DataSourceTransactionManager)managers.values().iterator().next()).getDataSource());
            }finally{manager.getTestContext().markApplicationContextDirty(org.springframework.test.annotation.DirtiesContext.HierarchyMode.EXHAUSTIVE);}
        }finally{CONTEXT_FIXTURE.remove();}
    }
    @ParameterizedTest @ValueSource(strings={"B","C"}) void futurePolicyCanBeValidatedWithoutCreatingPool(String stage) {
        var p = permit(stage); assertTrue(p.realExecution()); assertEquals(stage,p.candidateStage());
        assertEquals("18cc9c47-58ca-4909-b667-f63907b748df",p.runId()); assertFalse(p.toString().contains("unit-only"));
    }
    @ParameterizedTest @ValueSource(strings={"B","C"}) void approvalIsRequiredEvenWithOtherwiseValidPolicy(String stage) {
        System.setProperty("smds.it.phase",stage); System.setProperty("smds.it.real-authorized","false");
        var ex = assertThrows(TestDatabaseGuard.Rejected.class,()->TestDatabaseGuard.validateIntegration(environment(stage)));
        assertTrue(ex.getMessage().endsWith("REAL_CONNECTION_NOT_IMPLEMENTED"));
    }
    static Stream<Arguments> invalidRealInputs() {
        return Stream.of(Arguments.of("TEST_DB_USERNAME","root"), Arguments.of("TEST_DB_USERNAME","smds_it_setup_member5"),
                Arguments.of("TEST_DB_USERNAME",IntegrationTargetPolicy.USER_C), Arguments.of("TEST_DB_NAME","dormitory_management"),
                Arguments.of("TEST_DB_HOST","localhost"), Arguments.of("TEST_DB_PORT","3307"),
                Arguments.of("TEST_DB_RUN_ID","not-a-uuid"), Arguments.of("TEST_DB_PASSWORD",IntegrationTargetPolicy.SYNTHETIC_SECRET),
                Arguments.of("TEST_DB_APPROVAL_ID","not-approved"));
    }
    @ParameterizedTest @MethodSource("invalidRealInputs") void realPolicyRejectsUnsafeConfiguration(String key,String value) {
        permit("B"); var e = environment("B"); e.withProperty(key,value);
        assertThrows(TestDatabaseGuard.Rejected.class,()->TestDatabaseGuard.validateIntegration(e));
    }
    private static List<RealDatabaseInspector.TableGrant> grants(String stage) {
        var rows = new ArrayList<RealDatabaseInspector.TableGrant>();
        for (String table : List.of("foundation_probe","foundation_audit")) {
            for (String privilege : stage.equals("B") ? List.of("SELECT") : List.of("SELECT","INSERT","UPDATE","DELETE")) {
                rows.add(new RealDatabaseInspector.TableGrant(IntegrationTargetPolicy.NAME,table,privilege,"NO"));
            }
        }
        return rows;
    }
    @ParameterizedTest @ValueSource(strings={"B","C"}) void exactTablePrivilegesAreAccepted(String stage) throws Exception {
        String account = stage.equals("B") ? IntegrationTargetPolicy.USER_B : IntegrationTargetPolicy.USER_C;
        RealDatabaseInspector.verifySnapshot(stage,account,account+"@127.0.0.1","NONE",List.of(),0,0,0,grants(stage));
        var lines = new ArrayList<String>(); lines.add("GRANT USAGE ON *.* TO `"+account+"`@`127.0.0.1`");
        for(String table:List.of("foundation_probe","foundation_audit")) {
            lines.add("GRANT "+(stage.equals("B")?"SELECT":"SELECT, INSERT, UPDATE, DELETE")+" ON `"+IntegrationTargetPolicy.NAME+"`.`"+table+"` TO `"+account+"`@`127.0.0.1`");
        }
        RealDatabaseInspector.verifyGrantLines(stage,account,lines);
    }
    @ParameterizedTest @ValueSource(strings={"SELECT","ROLE_ADMIN","FILE","GRANT OPTION"})
    void globalPrivilegesAreNeverAccepted(String privilege) {
        assertThrows(SQLException.class,()->RealDatabaseInspector.verifySnapshot("C",IntegrationTargetPolicy.USER_C,
                IntegrationTargetPolicy.USER_C+"@127.0.0.1","NONE",List.of(privilege),0,0,0,grants("C")));
    }
    @ParameterizedTest @ValueSource(strings={"global","schema","role","column","routine","wrong-table","missing-dml","grant-option"})
    void excessOrInsufficientPermissionSnapshotsFailClosed(String kind) {
        var rows = grants("C");
        if(kind.equals("missing-dml")){rows.remove(0);}
        if(kind.equals("wrong-table")){rows.add(new RealDatabaseInspector.TableGrant("dormitory_management","sys_user","SELECT","NO"));}
        if(kind.equals("grant-option")){rows.set(0,new RealDatabaseInspector.TableGrant(IntegrationTargetPolicy.NAME,"foundation_probe","SELECT","YES"));}
        assertThrows(SQLException.class,()->RealDatabaseInspector.verifySnapshot("C",IntegrationTargetPolicy.USER_C,
                IntegrationTargetPolicy.USER_C+"@127.0.0.1",kind.equals("role")?"role_x":"NONE",
                kind.equals("global")?List.of("SELECT"):List.of(),kind.equals("schema")?1:0,kind.equals("column")?1:0,
                kind.equals("routine")?1:0,rows));
    }
    @ParameterizedTest @ValueSource(strings={"GRANT SELECT ON *.*", "GRANT EXECUTE ON PROCEDURE other.proc", "GRANT ROLE_ADMIN ON *.*", "GRANT role_x", "GRANT SELECT ON `dormitory_management`.`sys_user`"})
    void fullGrantOutputRejectsUnapprovedScope(String prefix) {
        assertThrows(SQLException.class,()->RealDatabaseInspector.verifyGrantLines("C",IntegrationTargetPolicy.USER_C,
                List.of(prefix+" TO `"+IntegrationTargetPolicy.USER_C+"`@`127.0.0.1`")));
    }
    private static Connection fake(AtomicInteger executions) {
        Connection[] c = new Connection[1];
        c[0] = (Connection)Proxy.newProxyInstance(RealPreparationIT.class.getClassLoader(),new Class<?>[]{Connection.class},(p,m,a)->{
            if(m.getName().equals("prepareStatement") || m.getName().equals("createStatement")){
                Statement[] s=new Statement[1]; Class<?> api=m.getName().equals("prepareStatement")?PreparedStatement.class:Statement.class;
                s[0]=(Statement)Proxy.newProxyInstance(RealPreparationIT.class.getClassLoader(),new Class<?>[]{api},(sp,sm,sa)->{
                    if(sm.getName().equals("getConnection")){return c[0];}
                    if(sm.getName().startsWith("execute")){executions.incrementAndGet();if(sm.getReturnType()==int.class){return 1;}
                        if(sm.getReturnType()==ResultSet.class){return Proxy.newProxyInstance(RealPreparationIT.class.getClassLoader(),new Class<?>[]{ResultSet.class},(rp,rm,ra)->rm.getName().equals("getStatement")?s[0]:defaultValue(rm.getReturnType()));}}
                    return defaultValue(sm.getReturnType());
                });return s[0];
            }
            return defaultValue(m.getReturnType());
        });return c[0];
    }
    private static Object defaultValue(Class<?> type){if(type==boolean.class)return false;if(type==int.class)return 0;if(type==long.class)return 0L;return null;}
    @ParameterizedTest @ValueSource(strings={"SELECT * FROM dormitory_management.sys_user","USE dormitory_management","SELECT 1; DELETE FROM x","CALL x()","DROP TABLE x"})
    void formalDatabaseAndArbitrarySqlNeverReachJdbc(String sql) throws Exception {
        AtomicInteger count=new AtomicInteger();var c=ScopedJdbc.wrap(fake(count),permit("C"));
        assertThrows(SQLException.class,()->c.prepareStatement(sql));assertEquals(0,count.get());
    }
    @Test void bWriteIsRejectedBeforeDelegate() throws Exception {
        AtomicInteger count=new AtomicInteger();var c=ScopedJdbc.wrap(fake(count),permit("B"));
        assertThrows(SQLException.class,()->c.prepareStatement(ScopedSql.INSERT));assertEquals(0,count.get());
        assertThrows(SQLException.class,()->c.setReadOnly(false));
    }
    @Test void cRunScopeCannotBeChangedAndJdbcBackReferencesStayWrapped() throws Exception {
        AtomicInteger count=new AtomicInteger();var permit=permit("C");var c=ScopedJdbc.wrap(fake(count),permit);
        var s=c.prepareStatement(ScopedSql.ROW);s.setString(1,UUID.randomUUID().toString());s.setString(2,permit.runId());
        var r=s.executeQuery();assertSame(c,s.getConnection());assertSame(s,r.getStatement());
        assertThrows(SQLException.class,()->c.unwrap(Connection.class));assertThrows(SQLException.class,()->r.unwrap(ResultSet.class));
        assertThrows(SQLException.class,()->c.setCatalog("dormitory_management"));assertThrows(SQLException.class,c::getMetaData);
        s.setString(2,UUID.randomUUID().toString());assertThrows(SQLException.class,s::executeQuery);assertEquals(1,count.get());
    }
}

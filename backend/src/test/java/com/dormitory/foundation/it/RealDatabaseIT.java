package com.dormitory.foundation.it;

import com.dormitory.foundation.support.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

/** Not selected by A. B/C require an explicit, separately approved operational receipt. */
@IsolatedIntegrationDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RealDatabaseIT {
    @Autowired GuardedIntegrationDataSource source;
    @Autowired ConfigurableApplicationContext context;
    @Autowired ConfigurableEnvironment environment;
    @Autowired ObjectMapper json;
    private IntegrationTargetPolicy.Permit permit;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private ProbeService service;
    private Path journal;
    private final List<String> ownedIds = new ArrayList<>();
    private volatile boolean unsafe;

    @BeforeAll void prepare() throws Exception {
        permit = TestDatabaseGuard.validateIntegration(environment);
        assertTrue(permit.realExecution());
        var managers = context.getBeansOfType(PlatformTransactionManager.class);
        assertEquals(1,managers.size());
        var manager = managers.values().iterator().next();
        assertInstanceOf(DataSourceTransactionManager.class,manager);
        assertSame(source,((DataSourceTransactionManager)manager).getDataSource());
        jdbc = new JdbcTemplate(source); jdbc.setQueryTimeout(5); tx = new TransactionTemplate(manager);
        var interceptor = new TransactionInterceptor(); interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource()); interceptor.afterPropertiesSet();
        ProxyFactory proxy = new ProxyFactory(new ProbeService(jdbc,permit.runId()));
        proxy.setProxyTargetClass(true); proxy.addAdvice(interceptor); service=(ProbeService)proxy.getProxy();
        Path root=Path.of("target","foundation-database-validation",permit.runId()); Files.createDirectories(root);
        journal=root.resolve("cases.jsonl");
        record("run-start",Map.of("stage",permit.candidateStage(),"runId",permit.runId()));
    }
    @FunctionalInterface interface Checked {void run() throws Exception;}
    private DynamicTest test(String name,Checked action){return DynamicTest.dynamicTest(name,()->{
        if(unsafe){throw new AssertionError("PRIOR_UNRESOLVED_FAILURE_RUN_STOPPED");}
        ownedIds.clear(); record("case-start",Map.of("case",name)); Throwable failure=null;
        try {action.run();} catch(Throwable e){failure=e;}
        finally {
            if(permit.candidateStage().equals("C") && !unsafe){
                try {jdbc.update(ScopedSql.DELETE_AUDIT,permit.runId());jdbc.update(ScopedSql.DELETE_PROBE,permit.runId());
                    assertEquals(0,count(ScopedSql.COUNT_PROBE));assertEquals(0,count(ScopedSql.COUNT_AUDIT));
                    record("cleanup-ok",Map.of("case",name,"ownedIds",List.copyOf(ownedIds)));
                }catch(Throwable cleanup){record("cleanup-failed",Map.of("case",name,"ownedIds",List.copyOf(ownedIds),"error",safe(cleanup)));
                    unsafe=true;if(failure==null)failure=cleanup;}
            }
            record(failure==null?"case-pass":"case-fail",Map.of("case",name,"error",failure==null?"none":safe(failure)));
        }
        if(failure!=null){throw new AssertionError("ISOLATED_CASE_FAILED "+name+" "+safe(failure));}
    });}

    @TestFactory Stream<DynamicTest> approvedStageCases(){
        List<DynamicTest> cases=new ArrayList<>();
        cases.add(test("identity-and-pool",this::identity));
        cases.add(test("exact-effective-privileges",this::privileges));
        cases.add(test("server-denies-ungranted-control-table",this::insufficientPermission));
        cases.add(test("formal-schema-is-blocked-before-jdbc",this::formalBlocked));
        cases.add(test("wrong-account-and-target-zero-new-connections",this::wrongConfiguration));
        if(permit.candidateStage().equals("B")){
            cases.add(test("read-only-no-write-request-reaches-server",this::readOnly));
        }else{
            cases.add(test("spring-proxy-transaction-commit",this::commit));
            cases.add(test("checked-exception-full-rollback",this::rollback));
            cases.add(test("audit-failure-rolls-back-existing-main-row",this::auditFailure));
            cases.add(test("two-session-unique-claim",this::claim));
            cases.add(test("two-session-lock-timeout-and-recovery",this::lockTimeout));
            cases.add(test("own-run-data-isolation-and-cleanup",this::dataIsolation));
        }
        cases.add(test("connections-returned-to-pool",()->assertEquals(0,source.poolState().active())));
        return cases.stream();
    }
    private void identity() throws Exception {
        try(Connection c=source.getConnection();Statement s=c.createStatement();ResultSet r=s.executeQuery(ScopedSql.IDENTITY)){
            assertTrue(r.next());assertEquals(1,r.getInt(1));assertEquals(IntegrationTargetPolicy.NAME,r.getString(2));
            assertEquals(permit.account()+"@127.0.0.1",r.getString(3));assertEquals("8.0.45",r.getString(4));
            assertEquals("utf8mb4",r.getString(5));assertEquals("utf8mb4_0900_ai_ci",r.getString(6));
            assertTrue(source.poolState().total()>=1);
        }
        assertEquals(0,source.poolState().active());
    }
    private void privileges() throws Exception {
        try(Connection c=source.getConnection()){
            // Inspector has already verified all direct grants and absence of roles on checkout.
            try(Statement s=c.createStatement();ResultSet r=s.executeQuery(ScopedSql.GRANTS)){
                List<String> lines=new ArrayList<>();while(r.next())lines.add(r.getString(1));
                RealDatabaseInspector.verifyGrantLines(permit.candidateStage(),permit.account(),lines);
            }
        }
        record("privileges-ok",Map.of("onlyApprovedTables",true,"globalOrSchemaPrivileges",false,"roles",false));
    }
    private void formalBlocked() throws Exception {
        try(Connection c=source.getConnection()){
            int before=CountingDataSource.trace().count("approvedStatementExecuted");
            assertThrows(SQLException.class,()->c.prepareStatement("SELECT * FROM `dormitory_management`.`sys_user`"));
            assertThrows(SQLException.class,()->c.setCatalog("dormitory_management"));
            assertEquals(before,CountingDataSource.trace().count("approvedStatementExecuted"));
        }
        record("formal-denial-proof",Map.of("formalSqlForwarded",0,"permissionWhitelistVerified",true));
    }
    private void insufficientPermission() throws Exception {
        try(Connection c=source.getConnection();Statement s=c.createStatement()){
            SQLException ex=assertThrows(SQLException.class,()->s.executeQuery(ScopedSql.DENIED_CONTROL));
            assertEquals(1142,ex.getErrorCode());assertEquals("42000",ex.getSQLState());
            try(ResultSet r=s.executeQuery(ScopedSql.CONNECTION_ID)){assertTrue(r.next());}
            record("permission-denied-and-recovered",Map.of("code",ex.getErrorCode(),"sqlState",ex.getSQLState(),"formalDatabaseQueried",false));
        }
    }
    private void wrongConfiguration(){
        int before=CountingDataSource.trace().count("driverConnectCalls");
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("invalid-config-probe",Map.of("TEST_DB_USERNAME","root")));
        try{assertThrows(TestDatabaseGuard.Rejected.class,source::getConnection);}finally{environment.getPropertySources().remove("invalid-config-probe");}
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("invalid-config-probe",Map.of("TEST_DB_NAME","dormitory_management")));
        try{assertThrows(TestDatabaseGuard.Rejected.class,source::getConnection);}finally{environment.getPropertySources().remove("invalid-config-probe");}
        assertEquals(before,CountingDataSource.trace().count("driverConnectCalls"));
    }
    private void readOnly() throws Exception {
        try(Connection c=source.getConnection()){
            int before=CountingDataSource.trace().count("approvedStatementExecuted");
            assertTrue(c.isReadOnly());assertThrows(SQLException.class,()->c.setReadOnly(false));
            assertThrows(SQLException.class,()->c.prepareStatement(ScopedSql.INSERT));
            assertEquals(before,CountingDataSource.trace().count("approvedStatementExecuted"));
        }
    }
    private String id() throws Exception {String id=UUID.randomUUID().toString();ownedIds.add(id);record("owned-id",Map.of("id",id));return id;}
    private int count(String sql){return jdbc.queryForObject(sql,Integer.class,permit.runId());}
    private void commit() throws Exception {
        String id=id();try(Connection observer=source.getConnection()){
            long observerId=connectionId(observer);long workerId=service.commit(id,"commit",false);
            assertNotEquals(observerId,workerId);assertEquals(1,observerCount(observer,ScopedSql.COUNT_PROBE));
            assertEquals(1,observerCount(observer,ScopedSql.COUNT_AUDIT));record("commit-visible",Map.of("observer",observerId,"writer",workerId));
        }
    }
    private void rollback() throws Exception {
        String id=id();try(Connection observer=source.getConnection()){
            assertThrows(ProbeFailure.class,()->service.commit(id,"rollback",true));
            assertEquals(0,observerCount(observer,ScopedSql.COUNT_PROBE));assertEquals(0,observerCount(observer,ScopedSql.COUNT_AUDIT));
        }
    }
    private void auditFailure() throws Exception {
        String id=id();jdbc.update(ScopedSql.INSERT,id,permit.runId(),"audit-failure");
        try(Connection observer=source.getConnection()){
            Throwable failure=assertThrows(RuntimeException.class,()->service.process(id,""));
            assertTrue(safe(failure).contains("3819"));
            try(PreparedStatement s=observer.prepareStatement(ScopedSql.ROW)){s.setString(1,id);s.setString(2,permit.runId());
                try(ResultSet r=s.executeQuery()){assertTrue(r.next());assertEquals(0,r.getInt(1));assertEquals(0,r.getInt(2));}}
            assertEquals(0,observerCount(observer,ScopedSql.COUNT_AUDIT));record("audit-failure",Map.of("error",safe(failure),"mainRowRestored",true));
        }
    }
    private record Worker(boolean committed,int code,String state,long connectionId){}
    private void claim() throws Exception {
        String first=id(),second=id();CyclicBarrier barrier=new CyclicBarrier(2);ExecutorService executor=Executors.newFixedThreadPool(2);
        try{
            List<Future<Worker>> jobs=new ArrayList<>();for(String key:List.of(first,second)){jobs.add(executor.submit(()->{
                AtomicLong connection=new AtomicLong();try{tx.execute(status->{connection.set(jdbc.queryForObject(ScopedSql.CONNECTION_ID,Long.class));
                    try{barrier.await(10,TimeUnit.SECONDS);}catch(Exception e){throw new IllegalStateException("CLAIM_BARRIER_FAILED");}
                    jdbc.update(ScopedSql.INSERT,key,permit.runId(),"shared-claim");return null;});return new Worker(true,0,"00000",connection.get());
                }catch(RuntimeException e){SQLException sql=findSql(e);return new Worker(false,sql==null?-1:sql.getErrorCode(),sql==null?"none":sql.getSQLState(),connection.get());}
            }));}
            Worker a=jobs.get(0).get(25,TimeUnit.SECONDS),b=jobs.get(1).get(25,TimeUnit.SECONDS);
            assertNotEquals(a.connectionId,b.connectionId);assertNotEquals(a.committed,b.committed);
            Worker loser=a.committed?b:a;assertEquals(1062,loser.code);assertEquals("23000",loser.state);
            assertEquals(1,jdbc.queryForObject(ScopedSql.COUNT_LABEL,Integer.class,permit.runId(),"shared-claim"));
            record("claim",Map.of("session1",a.connectionId,"session2",b.connectionId,"winnerCount",1,"loserCode",loser.code));
        }finally{executor.shutdownNow();if(!executor.awaitTermination(15,TimeUnit.SECONDS)){unsafe=true;throw new AssertionError("WORKERS_NOT_TERMINATED_CLEANUP_DEFERRED");}}
    }
    private void lockTimeout() throws Exception {
        String id=id();jdbc.update(ScopedSql.INSERT,id,permit.runId(),"lock-timeout");
        ExecutorService executor=Executors.newFixedThreadPool(2);CountDownLatch held=new CountDownLatch(1),done=new CountDownLatch(1);
        AtomicLong holderId=new AtomicLong(),waiterId=new AtomicLong();
        try{
            Future<?> holder=executor.submit(()->tx.execute(s->{holderId.set(jdbc.queryForObject(ScopedSql.CONNECTION_ID,Long.class));
                jdbc.queryForList(ScopedSql.LOCK_ROW,id,permit.runId());held.countDown();
                try{if(!done.await(15,TimeUnit.SECONDS))throw new IllegalStateException("WAITER_TIMEOUT");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("LOCK_INTERRUPTED");}return null;}));
            Future<String> waiter=executor.submit(()->{try{if(!held.await(10,TimeUnit.SECONDS))throw new IllegalStateException("HOLDER_TIMEOUT");
                try{tx.execute(s->{waiterId.set(jdbc.queryForObject(ScopedSql.CONNECTION_ID,Long.class));int previous=jdbc.queryForObject(ScopedSql.READ_LOCK_TIMEOUT,Integer.class);
                    try{jdbc.update(ScopedSql.LOCK_TIMEOUT,1);jdbc.update(ScopedSql.UPDATE,id,permit.runId());}
                    finally{jdbc.update(ScopedSql.LOCK_TIMEOUT,previous);}return null;});return "NO_TIMEOUT";}
                catch(RuntimeException e){return safe(e);}
            }finally{done.countDown();}});
            String result=waiter.get(25,TimeUnit.SECONDS);holder.get(25,TimeUnit.SECONDS);
            record("lock-wait-result", Map.of("holder", holderId.get(), "waiter", waiterId.get(), "result", result));
            // Connector/J reports MySQL lock wait timeout 1205 as SQLState 40001.
            assertEquals("SQLException code=1205 state=40001", result);
            assertNotEquals(holderId.get(), waiterId.get());
            var row=jdbc.queryForMap(ScopedSql.ROW,id,permit.runId());assertEquals(0,((Number)row.get("value_count")).intValue());
            assertEquals(1,jdbc.update(ScopedSql.UPDATE,id,permit.runId()));
            record("lock-timeout",Map.of("holder",holderId.get(),"waiter",waiterId.get(),"error",result,"recovery",true));
        }finally{done.countDown();executor.shutdownNow();if(!executor.awaitTermination(15,TimeUnit.SECONDS)){unsafe=true;throw new AssertionError("WORKERS_NOT_TERMINATED_CLEANUP_DEFERRED");}}
    }
    private void dataIsolation() throws Exception {
        String id=id();jdbc.update(ScopedSql.INSERT,id,permit.runId(),"isolated");
        try(Connection c=source.getConnection();PreparedStatement s=c.prepareStatement(ScopedSql.DELETE_PROBE)){
            s.setString(1,UUID.randomUUID().toString());assertThrows(SQLException.class,s::executeUpdate);
        }
        assertEquals(1,count(ScopedSql.COUNT_PROBE));
    }
    private static long connectionId(Connection c)throws SQLException{try(Statement s=c.createStatement();ResultSet r=s.executeQuery(ScopedSql.CONNECTION_ID)){r.next();return r.getLong(1);}}
    private int observerCount(Connection c,String sql)throws SQLException{try(PreparedStatement s=c.prepareStatement(sql)){s.setString(1,permit.runId());try(ResultSet r=s.executeQuery()){r.next();return r.getInt(1);}}}
    private synchronized void record(String event,Map<String,?> fields)throws Exception{
        Map<String,Object> entry=new LinkedHashMap<>();entry.put("stage",permit.candidateStage());entry.put("runId",permit.runId());entry.put("event",event);entry.put("fields",fields);
        Files.writeString(journal,json.writeValueAsString(entry)+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static SQLException findSql(Throwable error){for(int n=0;error!=null&&n<20;n++,error=error.getCause()){if(error instanceof SQLException s)return s;}return null;}
    private static String safe(Throwable error){SQLException s=findSql(error);return s==null?error.getClass().getSimpleName():"SQLException code="+s.getErrorCode()+" state="+s.getSQLState();}
    @AfterAll void close()throws Exception{source.close();assertTrue(source.poolState().closed());assertEquals(0,source.poolState().total());if(journal!=null)record("pool-closed",Map.of("total",0,"active",0));}

    public static class ProbeFailure extends Exception{private static final long serialVersionUID=1L;}
    public static class ProbeService{
        private final JdbcTemplate jdbc;private final String runId;
        public ProbeService(JdbcTemplate jdbc,String runId){this.jdbc=jdbc;this.runId=runId;}
        @Transactional(rollbackFor=Exception.class)
        public long commit(String id,String label,boolean fail)throws ProbeFailure{
            long connection=jdbc.queryForObject(ScopedSql.CONNECTION_ID,Long.class);
            jdbc.update(ScopedSql.INSERT,id,runId,label);jdbc.update(ScopedSql.UPDATE,id,runId);
            jdbc.update(ScopedSql.INSERT_AUDIT,UUID.randomUUID().toString(),id,runId,"ok");
            if(fail)throw new ProbeFailure();return connection;
        }
        @Transactional(rollbackFor=Exception.class)
        public void process(String id,String note){jdbc.update(ScopedSql.UPDATE,id,runId);jdbc.update(ScopedSql.INSERT_AUDIT,UUID.randomUUID().toString(),id,runId,note);}
    }
}

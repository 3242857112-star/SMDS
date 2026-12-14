package com.dormitory.foundation.support;

import java.util.*;
import java.util.concurrent.atomic.*;
import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static com.dormitory.foundation.support.CourseTarget.*;

class CourseSafetyTest {
    @TempDir Path dir;
    SyntheticDataLedger ledger;
    @BeforeEach void setup()throws Exception{
        ledger=new SyntheticDataLedger(Files.createDirectory(dir.resolve(UUID.randomUUID().toString())));
    }
    @Test void validWithoutOpening(){
        var p=TestDatabaseGuard.course(APPROVAL,URL,false,Set.of());
        assertEquals(URL,p.url);
        assertThrows(IllegalStateException.class,()->p.create(URL+"&extra=true",()->fail("pool reached")));
    }
    @ParameterizedTest @ValueSource(strings={"ip","port","name","tls","formal","parameter","duplicate","admin","approval","hostlist","encoded","fallback"})
    void rejectBeforePool(String variant){
        String u=switch(variant){
            case "ip"->URL.replace("127.0.0.1","localhost");
            case "port"->URL.replace("3306","3307");
            case "name"->URL.replace(DB,"smds_test_member5_auth_it");
            case "formal"->URL.replace(DB,"dormitory_management");
            case "tls"->URL.replace("sslMode=REQUIRED&","");
            case "parameter"->URL+"&allowMultiQueries=true";
            case "duplicate"->URL+"&sslMode=DISABLED";
            case "hostlist"->URL.replace("127.0.0.1","127.0.0.1,localhost");
            case "encoded"->URL.replace(DB,"%73"+DB.substring(1));
            case "fallback"->"";
            default->URL;
        };
        blocked(variant.equals("approval")?"":APPROVAL,u,variant.equals("admin"),Set.of());
    }
    @ParameterizedTest @ValueSource(strings={"DB_NAME","TEST_DB_HOST","DB_PORT","SPRING_DATASOURCE_URL",
        "SPRING_DATASOURCE_HIKARI_JDBC_URL","SPRING_DATASOURCE_JNDI_NAME","SPRING_SQL_INIT_MODE",
        "SPRING_APPLICATION_JSON","SPRING_PROFILES_ACTIVE","JAVA_TOOL_OPTIONS","SMDS_IT_PHASE"})
    void overrides(String key){blocked(APPROVAL,URL,false,Set.of(key));}
    void blocked(String approval,String url,boolean admin,Set<String> keys){
        var pools=new AtomicInteger();var connects=new AtomicInteger();
        assertThrows(IllegalStateException.class,()->TestDatabaseGuard.course(approval,url,admin,keys)
            .create(url,()->{pools.incrementAndGet();return connects.incrementAndGet();}));
        assertEquals(0,pools.get());assertEquals(0,connects.get());
        System.out.println("COURSE_REJECT poolFactory=0 connector=0");
    }
    @Test void wiringWithoutConnection()throws Exception{
        var app=CourseServer.application();
        var calls=new AtomicInteger();
        var audit=new CourseAudit(ledger);
        app.addInitializers(context->{
            context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "random-port",Map.of("server.port","0")));
            context.getBeanFactory().registerSingleton("dataSource",new org.springframework.jdbc.datasource.AbstractDataSource(){
                public java.sql.Connection getConnection(){calls.incrementAndGet();throw new AssertionError();}
                public java.sql.Connection getConnection(String a,String b){return getConnection();}
            });
            context.getBeanFactory().registerSingleton("courseAudit",audit);
        });
        try(var ctx=IsolatedTestBootstrap.runCourse(app,TestDatabaseGuard.course(APPROVAL,URL,false,Set.of()))){
            assertTrue(ctx.getBean(org.apache.ibatis.session.SqlSessionFactory.class).getConfiguration().getInterceptors().contains(audit));
            assertEquals(1,ctx.getBeansOfType(javax.sql.DataSource.class).size());
        }
        assertEquals(0,calls.get());
    }
    static class Fake implements SyntheticDataLedger.Store {
        List<String> deletes=new ArrayList<>();Map<String,String> rows=new HashMap<>(),before;
        boolean committed,rolled;String error="";
        public void begin(){before=new HashMap<>(rows);}
        public void rollback(){rolled=true;rows=before;}
        public void commit(){committed=true;}
        public Map<String,String> scan(String t){
            String k=t+":1";return rows.containsKey(k)?Map.of(k,rows.get(k)):Map.of();
        }
        public int delete(String t,long id){
            deletes.add(t);rows.remove(t+":"+id);return t.equals(error)?0:1;
        }
    }
    Fake seeded(){
        var db=new Fake();
        for(String t:SyntheticDataLedger.ORDER){
            var e=new SyntheticDataLedger.Entry(t,1,"a".repeat(64),"seed");
            ledger.event("PENDING "+e.key()+" "+e.fingerprint()+" seed");
            ledger.settle(e,true);db.rows.put(e.key(),e.fingerprint());
        }
        return db;
    }
    @Test void exactNine()throws Exception{
        var db=seeded();ledger.clean(db);
        assertTrue(db.committed&&db.rows.isEmpty());assertEquals(SyntheticDataLedger.ORDER,db.deletes);
    }
    @Test void differentOwner(){
        var db=seeded();db.rows.put("room:1","b".repeat(64));
        assertThrows(IllegalStateException.class,()->ledger.clean(db));assertTrue(db.rolled&&db.deletes.isEmpty());
    }
    @Test void mismatchedCount(){
        var db=seeded();db.error="building";
        assertThrows(IllegalStateException.class,()->ledger.clean(db));assertTrue(db.rolled&&!db.committed);assertEquals(9,db.rows.size());
    }
    @Test void incompleteReceipt(){
        var db=seeded();ledger.event("PENDING room:2 x interrupted");
        assertThrows(IllegalStateException.class,()->ledger.clean(db));assertTrue(db.deletes.isEmpty());
    }
    @Test void lockEvenAfterTimeout(){
        var locked=new AtomicBoolean();
        assertThrows(IllegalStateException.class,()->CourseOperator.finish(ledger,()->{
            try{Thread.sleep(5000);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        },()->locked.set(true),25));
        assertTrue(locked.get());
    }
    @Test void lockFailure()throws Exception{
        assertThrows(IllegalStateException.class,()->CourseOperator.finish(ledger,()->{},()->check(false),1000));
        assertTrue(Files.readString(ledger.dir.resolve("ledger.tsv")).contains("LOCK_BLOCKED"));
    }
    @Test void wrongRunRefused()throws Exception{
        var db=seeded();
        Files.writeString(ledger.dir.resolve("ledger.tsv"),UUID.randomUUID()+"\tOWN room:1 x seed\n",StandardOpenOption.APPEND);
        assertThrows(IllegalStateException.class,()->ledger.clean(db));assertTrue(db.deletes.isEmpty());
    }
    @Test void unfinishedFaultPreventsStageAcceptance(){
        var audit=new CourseAudit(ledger);audit.arm("RoomMapper.status");
        assertThrows(IllegalStateException.class,()->audit.verifyFaults("ROOM_DISABLE"));
    }
    @Test void missingPrerequisiteOrWrongStatusBlocked()throws Exception{
        assertThrows(IllegalStateException.class,()->CourseServer.evidence(ledger,0,"ACTIVE_STAYS","cases"));
        Files.writeString(ledger.dir.resolve("cases.tsv"),"LOGIN_CSRF\tanon\tanon\tGET\t401\t200\tnone\tREAD\t-\tPASS");
        assertThrows(IllegalStateException.class,()->CourseServer.evidence(ledger,0,"LOGIN_CSRF","cases"));
    }
    @Test void thrownCloseStillLocks(){
        var locked=new AtomicBoolean();
        assertThrows(IllegalStateException.class,()->CourseOperator.finish(ledger,()->check(false),()->locked.set(true),1000));
        assertTrue(locked.get());
    }
    @Test void missingRowsStopBeforeDelete(){
        var db=seeded();
        var e=new SyntheticDataLedger.Entry("room",2,"f".repeat(64),"insert");
        ledger.event("PENDING "+e.key()+" "+e.fingerprint()+" insert");ledger.settle(e,true);
        db.rows.remove("building:1");
        assertThrows(IllegalStateException.class,()->ledger.clean(db));assertTrue(db.rolled&&db.deletes.isEmpty());
    }
    @Test void closesAndLocks(){
        List<String> events=new ArrayList<>();
        CourseOperator.finish(ledger,()->events.add("closed"),()->events.add("locked"),1000);
        assertEquals(List.of("closed","locked"),events);
    }
    @Test void responseBindingAndReplay()throws Exception{
        var observed=new CourseEvidence(ledger);
        var req=new org.springframework.mock.web.MockHttpServletRequest("GET","/api/auth/me");
        var res=new org.springframework.mock.web.MockHttpServletResponse();
        observed.doFilter(req,res,(r,s)->res.setStatus(401));
        var file=ledger.dir.resolve("observed.tsv");
        String record=String.join("\t","LOGIN_CSRF","anonymous","anon","GET-me","401","401","none","REJECT","-",res.getHeader("X-Course-Case"));
        Files.writeString(file,record);
        CourseServer.evidence(ledger,0,"LOGIN_CSRF","observed");
        observed.verify(file);
        assertThrows(IllegalStateException.class,()->observed.verify(file));
    }
    @Test void unexpectedServerFailureStopsRequests()throws Exception{
        CourseAudit.consumeFault();
        var observed=new CourseEvidence(ledger);
        var req=new org.springframework.mock.web.MockHttpServletRequest("GET","/api/auth/me");
        var res=new org.springframework.mock.web.MockHttpServletResponse();
        observed.doFilter(req,res,(r,s)->res.setStatus(500));
        observed.doFilter(req,res,(r,s)->fail("request after failure"));
        assertEquals(503,res.getStatus());
    }
    @Test void missingTLSOrWrongEffectivePoolUrlCannotConstruct(){
        var p=TestDatabaseGuard.course(APPROVAL,URL,false,Set.of());
        var env=new org.springframework.mock.env.MockEnvironment();
        env.setActiveProfiles("db");
        env.withProperty("DB_NAME",DB).withProperty("spring.datasource.username",USER)
            .withProperty("spring.datasource.url",URL).withProperty("spring.sql.init.mode","never")
            .withProperty("server.address","127.0.0.1");
        CourseTarget.spring(env,p);
        for(String key:List.of("spring.datasource.hikari.jdbc-url","spring.datasource.jndi-name","spring.datasource.type")){
            env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("overlay",Map.of(key,"invalid")));
            assertThrows(IllegalStateException.class,()->CourseTarget.spring(env,p));
            env.getPropertySources().remove("overlay");
        }
    }
    @Test void roomFaultOnlyOnce(){
        var audit=new CourseAudit(ledger);audit.arm("RoomMapper.status");
        audit.checkpoint("VisitorMapper.transition");
        assertThrows(IllegalStateException.class,()->audit.checkpoint("RoomMapper.status"));
        assertTrue(CourseAudit.consumeFault());
        assertDoesNotThrow(()->audit.checkpoint("RoomMapper.status"));
    }
}

package com.dormitory.foundation.support;

import java.util.*;
import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static com.dormitory.foundation.support.CourseFlow.State.*;

class CourseV2Test {
    @TempDir Path tmp;
    UUID id=UUID.randomUUID();
    Path dir,file;
    SyntheticDataLedger l;
    @BeforeEach void create()throws Exception{
        dir=Files.createDirectory(tmp.resolve(id.toString()));
        l=new SyntheticDataLedger(dir);
        file=dir.resolve("ledger.tsv");
    }
    static void reject(org.junit.jupiter.api.function.Executable fn){
        assertThrows(IllegalStateException.class,fn);
    }
    @ParameterizedTest @ValueSource(strings={"JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS","CLASSPATH","MAVEN_OPTS",
        "SPRING_CONFIG_LOCATION","DB_URL","DB_PASSWORD","SPRING_APPLICATION_JSON","JAVA_HOME","MYSQL_PWD","password"})
    void inherited(String key){reject(()->CourseTrust.runtime(Set.of(key),List.of()));}
    @ParameterizedTest @ValueSource(strings={"-Dspring.config.location=file:/x","-javaagent:x","-Ddb.password=mock","-Djavax.net.ssl.trustStore=x"})
    void jvm(String option){reject(()->CourseTrust.runtime(Set.of("TEMP"),List.of(option)));}
    @Test void instance(){
        CourseTrust.uuid(id.toString(),id.toString());
        reject(()->CourseTrust.uuid(null,id.toString()));
        reject(()->CourseTrust.uuid("bad","bad"));
        reject(()->CourseTrust.uuid(id.toString(),UUID.randomUUID().toString()));
    }
    @Test void adminRights(){reject(()->CourseOperator.privileges(Set.of("PROCESS")));}
    @Test void account(){
        var trust=new CourseTrust(id,"","admin@localhost","");
        trust.account(CourseTarget.USER,"127.0.0.1",id.toString());
        reject(()->trust.account("root","127.0.0.1",id.toString()));
        reject(()->trust.account(CourseTarget.USER,"% ",id.toString()));
        reject(()->trust.account(CourseTarget.USER,"127.0.0.1","old"));
        reject(()->CourseOperator.lockFresh(null,"","","",id));
    }
    @Test void duplicate(){reject(()->new SyntheticDataLedger(dir));}
    SyntheticDataLedger.Entry seed(){
        var row=new SyntheticDataLedger.Entry("room",1,"a".repeat(64),"seed");
        l.event("PENDING room:1 "+row.fingerprint()+" seed");return row;
    }
    @Test void pending(){seed();reject(l::owned);}
    @Test void unknown(){l.settle(seed(),true);l.event("UNKNOWN room:1");reject(l::owned);}
    @Test void changed()throws Exception{
        l.settle(seed(),true);Files.writeString(file,Files.readString(file).replace("room:1","room:2"));reject(l::owned);
    }
    @Test void missing()throws Exception{
        l.settle(seed(),true);l.event("END");
        Files.write(file,Files.readAllLines(file).subList(0,2));reject(l::owned);
    }
    @Test void handoff()throws Exception{
        var folder=Files.createDirectory(tmp.resolve(UUID.randomUUID().toString()));
        byte[] k=new java.security.SecureRandom().generateSeed(32);
        var parent=new SyntheticDataLedger(folder,k.clone(),false);
        parent.event("HANDOFF");
        reject(()->new SyntheticDataLedger(folder,new byte[32],true));
        var child=new SyntheticDataLedger(folder,k,true);
        assertArrayEquals(new byte[32],k);
        child.event("SEALED_CLOSED");
        parent.resume("SEALED_CLOSED");
        reject(parent::requireClosed);
    }
    @Test void faultProof(){
        var c=new CourseEvidence.Case("1",new CourseEvidence.Plan("POST","/api/rooms/1/status",500,"RoomMapper.status"));
        reject(()->c.prove(500,"a","a"));c.injected=true;
        reject(()->c.prove(500,"a","a"));c.rolled=true;
        reject(()->c.prove(500,"a","b"));reject(()->c.prove(200,"a","a"));
        reject(()->c.prove(500,"a","a"));
        c.cause=new CourseAudit.ControlledFault();c.resolved=true;
        c.prove(500,"a","a");
    }
    @Test void drain()throws Exception{
        var h=new CourseEvidence(l);assertTrue(h.enter());reject(()->h.drain(true,1));
        h.leave();assertFalse(h.enter());reject(()->h.drain(true,1));
    }
    @Test void stop()throws Exception{
        var h=new CourseEvidence(l);h.drain(true,10);assertFalse(h.enter());reject(()->h.next(0));
    }
    @Test void cleanup(){
        var flow=new CourseFlow(l);reject(()->flow.approve(true));flow.move(UNKNOWN);
        reject(()->flow.move(AUTHORIZED));reject(()->flow.clean(null));
    }
    @Test void digest()throws Exception{
        CourseTrust.digest(new byte[0],"E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855");
        reject(()->CourseTrust.digest(new byte[]{1},"E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855"));
    }
    @Test void noCredentialLog()throws Exception{
        var h=new CourseEvidence(l);
        var req=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/auth/login");
        req.setContent("fake-sensitive-123".getBytes());req.addHeader("Cookie","fake-sensitive-123");
        h.doFilter(req,new org.springframework.mock.web.MockHttpServletResponse(),(a,b)->{throw new RuntimeException("fake-sensitive-123");});
        assertFalse(Files.readString(file).contains("fake-sensitive-123"));assertFalse(h.enter());
    }
    @Test void commandContainsOnlyPinnedInputs(){
        var cmd=CourseOperator.childCommand(id);
        assertEquals(List.of("-cp",System.getProperty("java.class.path"),CourseOperator.class.getName(),
            CourseTarget.APPROVAL,"app",id.toString()),cmd.subList(1,cmd.size()));
        assertEquals(7,cmd.size());
    }
    @Test void neverAdvanceWithoutSeal(){
        var f=new CourseFlow(l);
        for(var next:List.of(AUTHORIZED,INITIALIZING,READY,RUNNING))f.move(next);
        reject(()->f.move(STOP_REQUESTED));reject(f::confirmClosed);reject(()->f.approve(true));
    }
    @Test void unplannedFailure(){
        var c=new CourseEvidence.Case("2",null);
        c.injected=true;c.rolled=true;
        reject(()->c.prove(500,"a","a"));
    }
    @Test void unknownOrMixedTransaction(){
        var c=new CourseEvidence.Case("3",new CourseEvidence.Plan("POST","/api/rooms/1/status",500,"RoomMapper.status"));
        c.injected=true;c.rolled=true;c.unknown=true;
        reject(()->c.prove(500,"a","a"));c.unknown=false;c.committed=true;
        reject(()->c.prove(500,"a","a"));
    }
    @Test void commitAcknowledgementLost()throws Exception{
        l.settle(seed(),true);
        var db=new CourseSafetyTest.Fake(){
            public void commit(){throw new IllegalArgumentException();}
        };
        db.rows.put("room:1","a".repeat(64));
        assertThrows(IllegalArgumentException.class,()->l.clean(db));
        assertTrue(Files.readString(file).contains("UNKNOWN CLEANUP"));reject(l::owned);
    }
    @Test void wrongFaultStage(){
        var h=new CourseEvidence(l);
        reject(()->h.plan(new CourseEvidence.Plan("POST","/api/rooms/1/status",500,"RoomMapper.status")));
    }
    @Test void mockServerAndReceipt()throws Exception{
        var t=new CourseTrust(id,id.toString(),"admin@localhost","");
        var conn=org.mockito.Mockito.mock(java.sql.Connection.class);
        var statement=org.mockito.Mockito.mock(java.sql.Statement.class);
        var result=org.mockito.Mockito.mock(java.sql.ResultSet.class);
        org.mockito.Mockito.when(conn.createStatement()).thenReturn(statement);
        org.mockito.Mockito.when(statement.executeQuery(org.mockito.Mockito.anyString())).thenReturn(result);
        org.mockito.Mockito.when(result.next()).thenReturn(true,false,true,false,true,false);
        org.mockito.Mockito.when(result.getString(1)).thenReturn(UUID.randomUUID().toString(),id.toString(),CourseTarget.USER);
        org.mockito.Mockito.when(result.getString(2)).thenReturn("127.0.0.1");
        org.mockito.Mockito.when(result.getString(3)).thenReturn(id.toString());
        reject(()->t.verifyServer(conn));
        t.verifyServer(conn);
        reject(()->t.verifyReceipt(conn,UUID.randomUUID()));
        t.verifyReceipt(conn,id);
        org.mockito.Mockito.verify(statement,org.mockito.Mockito.never()).executeUpdate(org.mockito.Mockito.anyString());
    }
    @Test void sealedCleanup()throws Exception{
        var flow=new CourseFlow(l);
        for(var next:List.of(AUTHORIZED,INITIALIZING,READY,RUNNING))flow.move(next);
        l.settle(seed(),true);
        new CourseEvidence(l).drain(true,10);
        l.event("SEALED_CLOSED");flow.confirmClosed();flow.move(LOCKED);
        reject(()->flow.approve(false));flow.approve(true);
        var db=new CourseSafetyTest.Fake();db.rows.put("room:1","a".repeat(64));
        flow.clean(db);assertTrue(db.committed&&db.rows.isEmpty());reject(()->flow.clean(db));
        flow.move(VERIFIED_ZERO);
    }
    @Test void browserGateRequiresExactRun(){
        assertEquals(12,CourseServer.STEPS.indexOf("BROWSER_E2E"));
        reject(()->CourseServer.phaseGate(null,id));
        reject(()->CourseServer.phaseGate("STOP",id));
        reject(()->CourseServer.phaseGate("MYSQL_VERIFIED "+UUID.randomUUID(),id));
        CourseServer.phaseGate("MYSQL_VERIFIED "+id,id);
    }
    @Test void intermediateDrainPreservesPause()throws Exception{
        var h=new CourseEvidence(l);
        h.drain(false,10);
        assertFalse(h.enter());
        h.next(0);
        assertTrue(h.enter());h.leave();
        h.drain(true,10);
        assertFalse(h.enter());
    }
}

package com.dormitory.modules.visitor;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import com.dormitory.exception.BusinessException;
import com.dormitory.exception.GlobalExceptionHandler;
import com.dormitory.modules.visitor.VisitorApi.*;
import com.dormitory.modules.visitor.VisitorMapper.*;
import com.dormitory.modules.visitor.VisitorPorts.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class VisitorServiceTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026,12,10,9,30,0,123_000_000);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS");
    private final VisitorPorts ports = mock(VisitorPorts.class);
    private final VisitorMapper mapper = mock(VisitorMapper.class);
    private final VisitorService service = new VisitorService(ports, mapper);

    @BeforeEach void setup() {
        when(ports.requireActor()).thenReturn(new Actor(11,Scope.MANAGED_BUILDINGS));
        when(ports.parseId(anyString())).thenAnswer(call -> Long.parseLong(call.getArgument(0)));
        when(ports.parseTime(anyString())).thenAnswer(call -> LocalDateTime.parse(call.getArgument(0),TIME));
        when(ports.formatTime(any())).thenAnswer(call -> TIME.format(call.getArgument(0)));
        when(ports.now()).thenReturn(NOW);
        when(ports.lockStudent(101)).thenReturn(true);
        when(ports.locateStay(301,101)).thenReturn(201L);
        when(ports.matchesLockedStay(301,101,201)).thenReturn(true);
        when(ports.lockRoom(201)).thenReturn(new Room(201,11,true,true));
        when(ports.requireLockedRoom(201)).thenReturn(new Room(201,11,true,true));
        when(ports.lockAndCheckActiveAccommodation(101,201)).thenReturn(true);
        when(mapper.detail(1)).thenReturn(row(Status.REGISTERED));
    }

    @Test void registrationLocksParentsThenChecksNormalizedDuplicateAndWritesNoLog() {
        // MyBatis returns null for an absent boxed ID; Mockito otherwise defaults boxed numbers to zero.
        when(mapper.lockDuplicate(any())).thenReturn(null);
        when(mapper.insert(any())).thenAnswer(call -> {
            Draft draft = call.getArgument(0);
            assertEquals(new Duplicate(301,101,201,"来访者",null,NOW),draft.visit);
            assertEquals(11,draft.registeredBy);
            draft.setId(1L);
            return 1;
        });
        var result = service.register(create());
        assertEquals("1",result.id());
        assertEquals("********1234",result.phoneMasked());
        var order = inOrder(ports,mapper);
        order.verify(ports).lockStudent(101);
        order.verify(ports).lockRoom(201);
        order.verify(ports).matchesLockedStay(301,101,201);
        order.verify(mapper).lockDuplicate(new Duplicate(301,101,201,"来访者",null,NOW));
        order.verify(mapper).insert(argThat(draft -> draft.visit.accommodationId() == 301));
        verify(mapper,never()).appendLog(anyLong(),anyLong(),anyString(),any(),any());
    }

    @Test void rejectsMissingOrInactiveAssociationAndRechecksItUnderLock() {
        when(ports.locateStay(301,101)).thenReturn(null);
        assertEquals(409, assertThrows(BusinessException.class, () -> service.register(create())).getStatus().value());
        when(ports.locateStay(301,101)).thenReturn(201L);
        when(ports.matchesLockedStay(301,101,201)).thenReturn(false);
        assertEquals(409, assertThrows(BusinessException.class, () -> service.register(create())).getStatus().value());
        verify(mapper,never()).insert(any());
    }

    @Test void duplicateAndOutOfScopeRequestsNeverWrite() {
        when(mapper.lockDuplicate(any())).thenReturn(1L);
        assertEquals(409, assertThrows(BusinessException.class, () -> service.register(create())).getStatus().value());
        when(ports.requireActor()).thenReturn(new Actor(102,Scope.SELF));
        assertEquals(403, assertThrows(BusinessException.class, () -> service.register(create())).getStatus().value());
        verify(mapper,never()).insert(any());
    }

    @Test void enterRequiresCurrentAccommodationAndAppendsAuditAfterCas() {
        Key current = key(Status.REGISTERED,0,null);
        when(mapper.locate(1)).thenReturn(current);
        when(mapper.lock(1)).thenReturn(current);
        when(mapper.detail(1)).thenReturn(row(Status.INSIDE));
        when(mapper.transition(current,Status.INSIDE,NOW,11,"备注")).thenReturn(1);
        when(mapper.appendLog(1,11,"ENTER",NOW,"备注")).thenReturn(1);
        assertEquals("INSIDE",service.enter(1,new Action(0L,"备注")).status());
        var order = inOrder(ports,mapper);
        order.verify(ports).lockStudent(101);
        order.verify(ports).lockRoom(201);
        order.verify(ports).lockAndCheckActiveAccommodation(101,201);
        order.verify(mapper).lock(1);
        order.verify(mapper).transition(current,Status.INSIDE,NOW,11,"备注");
        order.verify(mapper).appendLog(1,11,"ENTER",NOW,"备注");

        when(ports.lockAndCheckActiveAccommodation(101,201)).thenReturn(false);
        assertEquals(409,assertThrows(BusinessException.class, () -> service.enter(1,new Action(0L,null))).getStatus().value());
        verify(mapper,times(1)).appendLog(anyLong(),anyLong(),anyString(),any(),any());
    }

    @Test void staleVersionAndFailedAuditDoNotReportSuccess() {
        Key current = key(Status.REGISTERED,1,null);
        when(mapper.locate(1)).thenReturn(current);
        when(mapper.lock(1)).thenReturn(current);
        assertEquals(409,assertThrows(BusinessException.class, () -> service.enter(1,new Action(0L,null))).getStatus().value());
        verify(mapper,never()).transition(any(),any(),any(),anyLong(),any());
        when(mapper.transition(current,Status.INSIDE,NOW,11,null)).thenReturn(1);
        assertThrows(IllegalStateException.class, () -> service.enter(1,new Action(1L,null)));
        verify(mapper,never()).detail(1);
    }

    @Test void leaveFailsWhenItsLogIsMissing() {
        Key inside = key(Status.INSIDE,1,NOW.minusMinutes(1));
        when(mapper.locate(1)).thenReturn(inside);
        when(mapper.lock(1)).thenReturn(inside);
        when(mapper.transition(inside,Status.LEFT,NOW,11,"离场")).thenReturn(1);

        assertThrows(IllegalStateException.class, () -> service.leave(1,new Action(1L,"离场")));
        var order = inOrder(mapper);
        order.verify(mapper).transition(inside,Status.LEFT,NOW,11,"离场");
        order.verify(mapper).appendLog(1,11,"LEAVE",NOW,"离场");
        verify(mapper,never()).detail(1);
    }

    @Test void failedLogRollsBackVisitorStatusThroughTransactionProxy() {
        var database = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
        try {
            var jdbc = new JdbcTemplate(database);
            jdbc.execute("CREATE TABLE visitor_fixture (id BIGINT PRIMARY KEY, status VARCHAR(20), version BIGINT)");
            jdbc.update("INSERT INTO visitor_fixture VALUES (1, 'REGISTERED', 0)");
            Key current = key(Status.REGISTERED,0,null);
            when(mapper.locate(1)).thenReturn(current);
            when(mapper.lock(1)).thenReturn(current);
            when(mapper.transition(current,Status.INSIDE,NOW,11,null)).thenAnswer(call ->
                    jdbc.update("UPDATE visitor_fixture SET status = 'INSIDE', version = 1 WHERE id = 1"));
            when(mapper.appendLog(1,11,"ENTER",NOW,null)).thenReturn(0);

            var interceptor = new TransactionInterceptor();
            interceptor.setTransactionManager(new DataSourceTransactionManager(database));
            interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
            var factory = new ProxyFactory(service);
            factory.setProxyTargetClass(true);
            factory.addAdvice(interceptor);
            VisitorService transactionalService = (VisitorService) factory.getProxy();

            assertThrows(IllegalStateException.class, () -> transactionalService.enter(1,new Action(0L,null)));
            verify(mapper).appendLog(1,11,"ENTER",NOW,null);
            assertEquals("REGISTERED",jdbc.queryForObject("SELECT status FROM visitor_fixture WHERE id = 1",String.class));
            assertEquals(0L,jdbc.queryForObject("SELECT version FROM visitor_fixture WHERE id = 1",Long.class));
        } finally {
            database.shutdown();
        }
    }

    @Test void cancellationWithCurrentVersionRejectsAnInsideVisitor() {
        Key inside = key(Status.INSIDE,1,NOW);
        when(mapper.locate(1)).thenReturn(inside);
        when(mapper.lock(1)).thenReturn(inside);

        assertEquals(409,assertThrows(BusinessException.class,
                () -> service.cancel(1,new Cancel(1L,"取消"))).getStatus().value());
        verify(mapper,never()).transition(any(),any(),any(),anyLong(),any());
        verify(mapper,never()).appendLog(anyLong(),anyLong(),anyString(),any(),any());
    }

    @Test void leaveUsesHistoricalRoomAndCancelDoesNotCreateAudit() {
        Key inside = key(Status.INSIDE,1,NOW.minusMinutes(1));
        when(mapper.locate(1)).thenReturn(inside);
        when(mapper.lock(1)).thenReturn(inside);
        when(ports.lockStudent(101)).thenReturn(false);
        when(ports.lockRoom(201)).thenReturn(new Room(201,11,false,false));
        when(mapper.transition(inside,Status.LEFT,NOW,11,null)).thenReturn(1);
        when(mapper.appendLog(1,11,"LEAVE",NOW,null)).thenReturn(1);
        when(mapper.detail(1)).thenReturn(row(Status.LEFT));
        assertEquals("LEFT",service.leave(1,new Action(1L,null)).status());
        verify(ports,never()).lockAndCheckActiveAccommodation(anyLong(),anyLong());

        Key registered = key(Status.REGISTERED,0,null);
        when(ports.requireActor()).thenReturn(new Actor(101,Scope.SELF));
        when(mapper.locate(1)).thenReturn(registered);
        when(mapper.lock(1)).thenReturn(registered);
        when(mapper.transition(registered,Status.CANCELLED,NOW,101,"取消")).thenReturn(1);
        when(mapper.detail(1)).thenReturn(row(Status.CANCELLED));
        assertEquals("CANCELLED",service.cancel(1,new Cancel(0L," 取消 ")).status());
        verify(mapper,times(1)).appendLog(anyLong(),anyLong(),anyString(),any(),any());
    }

    @Test void listPassesIdenticalTrustedFilterAndMasksPhone() {
        var query = new Query(null,null,null,null,"REGISTERED","101",null,null,null,null,"a!%_");
        var page = new Page(1,10,false);
        var filter = new Filter(null,11L,Status.REGISTERED,101L,null,null,null,null,"%a!!!%!_%");
        when(ports.page(null,null,null,null)).thenReturn(page);
        when(mapper.count(filter)).thenReturn(1L);
        when(mapper.list(filter,page)).thenReturn(List.of(row(Status.REGISTERED)));
        var result = service.list(query);
        assertEquals(1L,result.total());
        assertEquals("********1234",result.records().get(0).phoneMasked());
        verify(mapper).count(filter);
        verify(mapper).list(filter,page);
        when(ports.requireActor()).thenReturn(new Actor(12,Scope.MANAGED_BUILDINGS));
        assertEquals(403,assertThrows(BusinessException.class, () -> service.detail(1)).getStatus().value());
        verify(mapper,never()).logs(1);
    }

    @Test void roomCancellationUsesOrderedCurrentRowsAndRefusesInside() {
        var lifecycle = new VisitorLifecycleService(ports,mapper);
        Key inside = key(Status.INSIDE,1,NOW);
        when(mapper.lockRoomLifecycleRows(201)).thenReturn(List.of(inside));
        assertEquals(409,assertThrows(BusinessException.class,
                () -> lifecycle.cancelRegisteredForRoom(201,"停用")).getStatus().value());
        verify(mapper,never()).transition(any(),any(),any(),anyLong(),any());
        Key registered = key(Status.REGISTERED,0,null);
        when(mapper.lockRoomLifecycleRows(201)).thenReturn(List.of(registered));
        when(mapper.transition(registered,Status.CANCELLED,NOW,11,"停用")).thenReturn(1);
        assertEquals(1,lifecycle.cancelRegisteredForRoom(201,"停用"));
        verify(ports,never()).lockStudent(anyLong());
        verify(mapper,never()).appendLog(anyLong(),anyLong(),anyString(),any(),any());
    }

    @Test void httpContractEnforcesStrictBodiesAndCreationStatus() throws Exception {
        var api = mock(VisitorService.class);
        var vo = new VisitorVO("1","来访者",null,"101","学生","201","201","301","楼栋",
                "探访",TIME.format(NOW),null,null,"REGISTERED","11","宿管",0,null,null,null,null,null,null,"301");
        when(api.register(any())).thenReturn(vo);
        when(api.enter(eq(1L),any())).thenReturn(vo);
        var mvc = MockMvcBuilders.standaloneSetup(new VisitorController(api,ports))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        String create = "{\"visitorName\":\"来访者\",\"studentId\":\"101\",\"accommodationId\":\"301\",\"purpose\":\"探访\",\"expectedAt\":\"2026-12-10 09:30:00.123\"}";
        mvc.perform(post("/api/visitors").contentType("application/json").content(create))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.id").value("1"));
        mvc.perform(post("/api/visitors").contentType("application/json").content(create.replace("\"101\"","101")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/visitors").contentType("application/json").content(create.replace("{","{\"operatorId\":99,")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/visitors/1/check-in").contentType("application/json").content("{\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mvc.perform(post("/api/visitors/1/check-in").contentType("application/json").content("{\"version\":0.9}"))
                .andExpect(status().isBadRequest());
        verify(api,times(1)).register(any());
        verify(api,times(1)).enter(eq(1L),any());
    }

    @Test void mybatisSqlUsesBoundSharedFiltersAndNullSafeCurrentDuplicateRead() throws Exception {
        var configuration = new Configuration();
        String file = "mapper/visitor/VisitorMapper.xml";
        try (var xml = getClass().getClassLoader().getResourceAsStream(file)) {
            new XMLMapperBuilder(Objects.requireNonNull(xml),configuration,file,configuration.getSqlFragments()).parse();
        }
        String ns = VisitorMapper.class.getName() + ".";
        var filter = new Filter(null,11L,Status.REGISTERED,null,null,null,null,null,"%a!!%");
        var args = Map.of("filter",filter,"page",new Page(2,10,true));
        var list = configuration.getMappedStatement(ns+"list").getBoundSql(args);
        var count = configuration.getMappedStatement(ns+"count").getBoundSql(args);
        assertEquals(sql(count.getSql()).split("WHERE ")[1],sql(list.getSql()).split("WHERE ")[1].split(" ORDER BY")[0]);
        assertEquals(10L,configuration.newMetaObject(args).getValue("page.offsetValue"));
        assertTrue(sql(list.getSql()).contains("ORDER BY v.created_at ASC, v.id ASC LIMIT ? OFFSET ?"));
        assertFalse(list.getSql().contains("%a!!%"));
        String duplicate = sql(configuration.getMappedStatement(ns+"lockDuplicate").getBoundSql(
                new Duplicate(301,101,201,"示例",null,NOW)).getSql());
        assertTrue(duplicate.contains("phone <=> ?"));
        assertTrue(duplicate.contains("status IN ('REGISTERED','INSIDE')"));
        assertTrue(duplicate.endsWith("FOR UPDATE"));
        var cancellation = configuration.getMappedStatement(ns+"lockRegisteredForStay")
                .getBoundSql(Map.of("accommodationId",301L));
        assertTrue(sql(cancellation.getSql()).contains("WHERE accommodation_id=? AND status='REGISTERED'"));
        assertFalse(sql(cancellation.getSql()).contains("created_at"));
        assertFalse(duplicate.contains("purpose"));
    }

    private static String sql(String text) { return text.strip().replaceAll("\\s+"," "); }
    private static Key key(Status status,long version,LocalDateTime entered) { return new Key(1,101,201,status,version,entered,null); }
    private static Create create() { return new Create(" 来访者 ","   ","探访",TIME.format(NOW),"101","301"); }
    private static Row row(Status status) {
        return new Row(1,"来访者","123456781234",101,"学生",201,"201",301,"楼栋",11,"探访",NOW,
                null,null,status,11,"宿管",0,NOW,NOW,null,null,null,null,301L);
    }
}

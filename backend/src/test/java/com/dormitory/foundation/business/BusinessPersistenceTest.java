package com.dormitory.foundation.business;

import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.dormitory.common.page.*;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.config.MyBatisPaginationConfig;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.StudentLockService;
import com.dormitory.security.scope.*;
import org.apache.ibatis.annotations.Param;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

class BusinessPersistenceTest {
    private DataSource source;
    private JdbcTemplate db;
    private AnnotationConfigApplicationContext context;

    @BeforeEach void setup() {
        var memory = new org.h2.jdbcx.JdbcDataSource();
        memory.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        source = memory;
        db = new JdbcTemplate(source);
        db.execute("CREATE TABLE sys_user(id BIGINT PRIMARY KEY, role VARCHAR(16), status VARCHAR(16))");
        db.update("INSERT INTO sys_user VALUES(101,'STUDENT','ACTIVE'),(102,'STUDENT','DISABLED'),(11,'DORM_MANAGER','ACTIVE')");
        db.execute("CREATE TABLE building(id BIGINT PRIMARY KEY, manager_id BIGINT NOT NULL)");
        db.execute("CREATE TABLE room(id BIGINT PRIMARY KEY, building_id BIGINT REFERENCES building(id), occupied_count INT NOT NULL)");
        db.execute("CREATE TABLE repair(id BIGINT PRIMARY KEY, student_id BIGINT NOT NULL, room_id BIGINT REFERENCES room(id), created_at TIMESTAMP(3), status VARCHAR(20), version INT NOT NULL)");
        db.execute("CREATE TABLE repair_log(id BIGINT PRIMARY KEY, repair_id BIGINT REFERENCES repair(id), action VARCHAR(24))");
        db.update("INSERT INTO building VALUES (1,11),(2,22)");
        db.update("INSERT INTO room VALUES (1,1,0),(2,2,0)");
        db.update("INSERT INTO repair VALUES (1,101,1,CURRENT_TIMESTAMP,'SUBMITTED',0),"
                + "(2,101,2,CURRENT_TIMESTAMP,'SUBMITTED',0),(3,102,1,CURRENT_TIMESTAMP,'SUBMITTED',0)");
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> source);
        context.register(Harness.class);
        context.refresh();
    }

    @AfterEach void close() {
        if (context != null) context.close();
        if (db != null) db.execute("SHUTDOWN");
    }

    @Test void countAndRecordsUseTheSameScopeIncludingOutOfRangePages() throws Exception {
        var bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(source);
        bean.setMapperLocations(new ClassPathResource("mapper/common/ScopeFragments.xml"),
                                new ClassPathResource("business-fixtures/ScopedRepairMapper.xml"));
        bean.setPlugins(new MyBatisPaginationConfig().mybatisPlusInterceptor());
        try (var session = Objects.requireNonNull(bean.getObject()).openSession()) {
            var mapper = session.getMapper(ScopedRepairMapper.class);
            assertPage(mapper, new DataScope.Self(101), 2, Set.of(1L, 2L));
            assertPage(mapper, new DataScope.ManagedBuildings(11), 2, Set.of(1L, 3L));
            assertPage(mapper, new DataScope.All(), 3, Set.of(1L, 2L, 3L));
            assertPage(mapper, new DataScope.ManagedBuildings(99), 0, Set.of());
            var scope = ScopeFilter.from(new DataScope.Self(101));
            var first = mapper.select(new PageRequest(1L, 1, "createdAt", "ASC").toMyBatisPage(), scope);
            assertEquals(1, first.getRecords().size());
            assertEquals(2, first.getTotal());
            var outside = mapper.select(new PageRequest(8L, 1, null, null).toMyBatisPage(), scope);
            assertEquals(2, outside.getTotal());
            assertTrue(outside.getRecords().isEmpty());
            assertEquals(0, mapper.select(new PageRequest(null, null, null, null).toMyBatisPage(), null).getTotal());
        }
    }

    private static void assertPage(ScopedRepairMapper mapper, DataScope scope, long count, Set<Long> expected) {
        var result = PageResult.from(mapper.select(new PageRequest(null, null, null, null).toMyBatisPage(), ScopeFilter.from(scope)));
        assertEquals(count, result.total());
        assertEquals(expected, Set.copyOf(result.records()));
    }

    @Test void participatedWriteAndAuditCommitTogether() {
        context.getBean(Coordinator.class).change(false);
        assertEquals(1, count("SELECT occupied_count FROM room WHERE id=1"));
        assertEquals(1, count("SELECT COUNT(*) FROM repair_log"));
    }

    @Test void downstreamFailureRollsBackBothOwnersAndAudit() {
        assertThrows(BusinessException.class, () -> context.getBean(Coordinator.class).change(true));
        assertEquals(0, count("SELECT occupied_count FROM room WHERE id=1"));
        assertEquals(0, count("SELECT COUNT(*) FROM repair_log"));
        assertEquals(0, count("SELECT version FROM repair WHERE id=1"));
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,
                () -> context.getBean(RoomCommand.class).increment());
    }

    @Test void studentLockRequiresWritableTransactionAndActiveStudent() {
        var locks = context.getBean(StudentLockService.class);
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,
                () -> locks.lockActiveStudents(List.of(101L)));
        var transaction = new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
        transaction.executeWithoutResult(status -> locks.lockActiveStudents(List.of(101L, 101L)));
        assertThrows(BusinessException.class,
                () -> transaction.executeWithoutResult(status -> locks.lockActiveStudents(List.of(102L))));
        assertThrows(BusinessException.class,
                () -> transaction.executeWithoutResult(status -> locks.lockActiveStudents(List.of(11L))));
        transaction.setReadOnly(true);
        assertThrows(IllegalStateException.class,
                () -> transaction.executeWithoutResult(status -> locks.lockActiveStudents(List.of(101L))));
    }

    @Test void competingUpdatesOnSeparateConnectionsHaveOneWinner() throws Exception {
        var gate = new CyclicBarrier(2);
        var connectionIds = ConcurrentHashMap.<Long>newKeySet();
        var manager = context.getBean(DataSourceTransactionManager.class);
        try (var a = source.getConnection(); var b = source.getConnection()) {
            assertNotSame(a, b);
        }
        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> task = () -> {
                try {
                    return new TransactionTemplate(manager).execute(status -> {
                        connectionIds.add(db.queryForObject("SELECT SESSION_ID()", Long.class));
                        try { gate.await(5, TimeUnit.SECONDS); }
                        catch (Exception broken) { throw new IllegalStateException("Concurrency barrier failed", broken); }
                        WriteChecks.exactlyOne(db.update("UPDATE repair SET version=version+1 WHERE id=1 AND version=0"));
                        return true;
                    });
                } catch (BusinessException conflict) {
                    assertEquals(409, conflict.getStatus().value());
                    return false;
                }
            };
            var first = executor.submit(task);
            var second = executor.submit(task);
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(2, connectionIds.size());
            assertEquals(1, count("SELECT version FROM repair WHERE id=1"));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private int count(String sql) { return Objects.requireNonNull(db.queryForObject(sql, Integer.class)); }

    public interface ScopedRepairMapper {
        IPage<Long> select(Page<Long> page, @Param("scope") ScopeFilter scope);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @Import(StudentLockService.class)
    static class Harness {
        @Bean JdbcTemplate jdbc(DataSource source) { return new JdbcTemplate(source); }
        @Bean DataSourceTransactionManager transactionManager(DataSource source) { return new DataSourceTransactionManager(source); }
        @Bean RoomCommand roomCommand(JdbcTemplate jdbc) { return new RoomCommand(jdbc); }
        @Bean Coordinator coordinator(JdbcTemplate jdbc, RoomCommand rooms) { return new Coordinator(jdbc, rooms); }
    }

    static class RoomCommand {
        final JdbcTemplate jdbc;
        RoomCommand(JdbcTemplate jdbc) { this.jdbc = jdbc; }
        @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
        public void increment() {
            WriteChecks.requireWriteTransaction();
            WriteChecks.exactlyOne(jdbc.update("UPDATE room SET occupied_count=occupied_count+1 WHERE id=1"));
        }
    }

    static class Coordinator {
        final JdbcTemplate jdbc;
        final RoomCommand rooms;
        Coordinator(JdbcTemplate jdbc, RoomCommand rooms) { this.jdbc = jdbc; this.rooms = rooms; }
        @Transactional(rollbackFor = Exception.class)
        public void change(boolean fail) {
            rooms.increment();
            WriteChecks.exactlyOne(jdbc.update("UPDATE repair SET version=version+1 WHERE id=1 AND version=0"));
            jdbc.update("INSERT INTO repair_log VALUES(1,1,'START')");
            if (fail) WriteChecks.exactlyOne(0);
        }
    }
}

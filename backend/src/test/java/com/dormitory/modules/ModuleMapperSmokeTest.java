package com.dormitory.modules;

import java.time.LocalDateTime;
import java.util.Map;
import com.dormitory.modules.visitor.VisitorMapper;
import com.dormitory.modules.visitor.VisitorPorts;
import java.util.UUID;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.dormitory.common.page.PageRequest;
import com.dormitory.config.MyBatisPaginationConfig;
import com.dormitory.security.scope.ScopeFilter;
import org.apache.ibatis.session.SqlSession;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

class ModuleMapperSmokeTest {
    private JdbcTemplate db;
    private SqlSession session;
    private org.mybatis.spring.SqlSessionTemplate transactionalSession;
    private org.springframework.transaction.support.TransactionTemplate transaction;
    private static final LocalDateTime AT = LocalDateTime.of(2026, 1, 1, 12, 0, 0, 123_000_000);

    @BeforeEach
    void open() throws Exception {
        var dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        db = new JdbcTemplate(dataSource);
        db.execute("CREATE TABLE building(id BIGINT PRIMARY KEY, code VARCHAR, name VARCHAR, address VARCHAR, "
                + "manager_id BIGINT, status VARCHAR, created_at TIMESTAMP(3), updated_at TIMESTAMP(3))");
        db.execute("CREATE TABLE room(id BIGINT PRIMARY KEY, building_id BIGINT, room_no VARCHAR, floor_no INT, "
                + "room_type VARCHAR, capacity INT, occupied_count INT, status VARCHAR, created_at TIMESTAMP(3), updated_at TIMESTAMP(3))");
        db.execute("CREATE TABLE accommodation(id BIGINT PRIMARY KEY, student_id BIGINT, room_id BIGINT, "
                + "active_student_id BIGINT, bed_no INT, check_in_at TIMESTAMP(3), check_out_at TIMESTAMP(3), "
                + "status VARCHAR, operator_id BIGINT, created_at TIMESTAMP(3))");
        db.execute("CREATE TABLE repair(id BIGINT PRIMARY KEY, student_id BIGINT, room_id BIGINT, "
                + "category VARCHAR, title VARCHAR, description VARCHAR, image_urls VARCHAR, status VARCHAR, "
                + "handler_id BIGINT, submitted_at TIMESTAMP(3), processed_at TIMESTAMP(3), completed_at TIMESTAMP(3), "
                + "version INT, created_at TIMESTAMP(3), updated_at TIMESTAMP(3))");
        db.execute("CREATE TABLE sys_user(id BIGINT PRIMARY KEY, name VARCHAR, identity_no VARCHAR)");
        db.execute("CREATE TABLE visitor(id BIGINT PRIMARY KEY, visitor_name VARCHAR, phone VARCHAR, student_id BIGINT, "
                + "room_id BIGINT, purpose VARCHAR, expected_at TIMESTAMP(3), entered_at TIMESTAMP(3), "
                + "left_at TIMESTAMP(3), status VARCHAR, registered_by BIGINT, version INT, created_at TIMESTAMP(3), "
                + "updated_at TIMESTAMP(3), cancelled_at TIMESTAMP(3), cancelled_by BIGINT, cancel_reason VARCHAR, accommodation_id BIGINT)");
        db.execute("CREATE TABLE repair_log(id BIGINT AUTO_INCREMENT PRIMARY KEY, repair_id BIGINT REFERENCES repair(id), "
                + "operator_id BIGINT, action VARCHAR, note VARCHAR NOT NULL, before_status VARCHAR, after_status VARCHAR, "
                + "operated_at TIMESTAMP(3), created_at TIMESTAMP(3))");
        db.update("INSERT INTO sys_user VALUES (101, '学生甲','T101'), (102, '学生乙','T102'), (11,'宿管甲','M11'), (22,'宿管乙','M22')");
        db.update("INSERT INTO visitor VALUES (1,'访客甲',NULL,101,10,'访问',?,NULL,NULL,'REGISTERED',101,0,?,?,NULL,NULL,NULL,NULL),"
                + "(2,'访客乙',NULL,102,20,'访问',?,NULL,NULL,'REGISTERED',102,0,?,?,NULL,NULL,NULL,NULL)",
                AT, AT, AT, AT, AT, AT);
        db.update("INSERT INTO building VALUES(1,'A','甲','北',11,'ACTIVE',?,?),(2,'B','乙','南',22,'ACTIVE',?,?)",
                AT, AT, AT, AT);
        db.update("INSERT INTO room VALUES(10,1,'101',1,'STANDARD',4,1,'AVAILABLE',?,?),"
                + "(20,2,'202',2,'STANDARD',4,1,'AVAILABLE',?,?)", AT, AT, AT, AT);
        db.update("INSERT INTO accommodation VALUES(100,101,10,101,1,?,NULL,'ACTIVE',11,?),"
                + "(200,102,20,102,2,?,NULL,'ACTIVE',22,?)", AT, AT, AT, AT);
        db.update("INSERT INTO repair VALUES(1,101,10,'OTHER','报修','测试',?,'SUBMITTED',NULL,?,NULL,NULL,0,?,?),"
                + "(2,102,20,'OTHER','另栋','测试',NULL,'SUBMITTED',NULL,?,NULL,NULL,0,?,?)",
                "[\"附件 α\"]", AT, AT, AT, AT, AT, AT);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mapper/**/*.xml"));
        factory.setPlugins(new MyBatisPaginationConfig().mybatisPlusInterceptor());
        var sqlFactory = java.util.Objects.requireNonNull(factory.getObject());
        session = sqlFactory.openSession();
        transactionalSession = new org.mybatis.spring.SqlSessionTemplate(sqlFactory);
        transaction = new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(dataSource));
    }

    @AfterEach
    void close() {
        if (session != null) session.close();
        if (db != null) db.execute("SHUTDOWN");
    }

    @Test
    void productionPageMappersApplySameScopeToRowsAndCount() {
        assertPage("building.BuildingMapper", new ScopeFilter(false, 101L, null), Map.of("code", "A"));
        assertPage("room.RoomMapper", new ScopeFilter(false, null, 11L), Map.of("building", 1L));
        assertPage("repair.RepairMapper", new ScopeFilter(false, null, 11L), Map.of("status", "SUBMITTED"));
    }

    @Test
    void accommodationMapperFiltersBothQueries() {
        String name = "com.dormitory.modules.accommodation.AccommodationMapper.";
        var scope = new ScopeFilter(false, null, 11L);
        var query = Map.of("scope", scope, "limit", 10, "offset", 0, "ascending", false);
        assertEquals(1, ((Number) session.selectOne(name + "count", query)).longValue());
        var rows = session.selectList(name + "list", query);
        assertEquals(1, rows.size());
        assertTrue(rows.get(0).toString().contains("studentNumber=T101"));
        assertTrue(rows.get(0).toString().contains("studentName=学生甲"));
        var filtered = new java.util.HashMap<String, Object>(query);
        filtered.put("filter", Map.of("studentId", 102L, "buildingId", 2L, "status", "ACTIVE"));
        assertEquals(0, ((Number) session.selectOne(name + "count", filtered)).longValue());
        assertTrue(session.selectList(name + "list", filtered).isEmpty());
        filtered.put("filter", Map.of("studentId", 101L, "buildingId", 1L, "status", "ACTIVE"));
        assertEquals(1, ((Number) session.selectOne(name + "count", filtered)).longValue());
        assertEquals(1, session.selectList(name + "list", filtered).size());
        assertEquals(10L, ((Number) session.selectOne(name + "activeRoom", Map.of("student", 101L))).longValue());
    }

    @Test
    void productionRepairMapperReadsNullableFieldsAndBindsJsonHandler() {
        var repair = session.selectOne("com.dormitory.modules.repair.RepairMapper.detail", Map.of("id", 1L));
        assertTrue(repair.toString().contains("附件 α"));
        assertTrue(repair.toString().contains("12:00:00.123"));
        assertTrue(repair.toString().contains("handlerId=null"));
        assertTrue(repair.toString().contains("studentName=学生甲"));
        assertTrue(repair.toString().contains("roomNo=101"));
    }

    @Test
    void visitorProjectionFiltersCountAndRowsWithMillisecondTime() {
        var mapper = session.getMapper(VisitorMapper.class);
        var filter = new VisitorMapper.Filter(null, 11L, VisitorMapper.Status.REGISTERED, null,
                null, null, AT, AT, null);
        assertEquals(1, mapper.count(filter));
        var rows = mapper.list(filter, new VisitorPorts.Page(1, 10, false));
        assertEquals(1, rows.size());
        assertEquals(101L, rows.get(0).studentId());
        assertEquals(AT, rows.get(0).expectedAt());
        assertNull(rows.get(0).phone());
    }

    @Test
    void repairTransitionAndAuditWriteShareTransactionAndRejectStaleVersion() {
        String mapper = "com.dormitory.modules.repair.RepairMapper.";
        var change = new java.util.HashMap<String, Object>();
        change.put("id", 1L);
        change.put("version", 0L);
        change.put("before", "SUBMITTED");
        change.put("after", "PROCESSING");
        change.put("handler", 11L);
        change.put("processed", AT);
        change.put("completed", null);
        change.put("now", AT);
        var event = new java.util.HashMap<String, Object>(Map.of(
                "id", 1L, "operator", 11L, "action", "START",
                "before", "SUBMITTED", "after", "PROCESSING", "at", AT));
        event.put("note", null);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status -> {
                    assertEquals(1, transactionalSession.update(mapper + "transition", change));
                    assertEquals(0, transactionalSession.update(mapper + "transition", change));
                    transactionalSession.insert(mapper + "append", event);
                }));
        assertEquals("SUBMITTED", db.queryForObject("SELECT status FROM repair WHERE id=1", String.class));
        assertEquals(0L, db.queryForObject("SELECT COUNT(*) FROM repair_log", Long.class));
        event.put("note", "已接单");
        transaction.executeWithoutResult(status -> {
            assertEquals(1, transactionalSession.update(mapper + "transition", change));
            assertEquals(1, transactionalSession.insert(mapper + "append", event));
        });        assertEquals("PROCESSING", db.queryForObject("SELECT status FROM repair WHERE id=1", String.class));
        assertEquals(1L, db.queryForObject("SELECT COUNT(*) FROM repair_log", Long.class));
    }

    @Test
    void competingRepairChangesHaveOnlyOneWinner() throws Exception {
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var connectionIds = java.util.concurrent.ConcurrentHashMap.<Long>newKeySet();
        try {
            java.util.concurrent.Callable<Integer> attempt = () -> transaction.execute(status -> {
                connectionIds.add(db.queryForObject("SELECT SESSION_ID()", Long.class));
                try {
                    barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new IllegalStateException("Concurrent test could not start both transactions", failure);
                }
                var parameters = new java.util.HashMap<String, Object>(Map.of(
                        "id", 1L, "version", 0L, "before", "SUBMITTED", "after", "PROCESSING",
                        "handler", 11L, "processed", AT, "now", AT));
                parameters.put("completed", null);
                return transactionalSession.update("com.dormitory.modules.repair.RepairMapper.transition", parameters);
            });
            var first = executor.submit(attempt);
            var second = executor.submit(attempt);
            assertEquals(1, first.get(8, java.util.concurrent.TimeUnit.SECONDS)
                    + second.get(8, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(2, connectionIds.size());
            assertEquals(1L, db.queryForObject("SELECT version FROM repair WHERE id=1", Long.class));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void roomOwnerRequiresCurrentTransactionLockAndRollsBackCount() {
        var locks = new com.dormitory.modules.room.RoomLocks(org.springframework.jdbc.core.simple.JdbcClient.create(db));
        assertThrows(IllegalStateException.class, () -> locks.requireLocked(10));
        transaction.executeWithoutResult(status -> {
            assertThrows(IllegalStateException.class, () -> locks.changeOccupiedCount(10, 1));
            var room = locks.lock(java.util.Set.of(10L)).get(10L);
            assertEquals(11L, room.managerId());
            locks.changeOccupiedCount(10, 1);
            assertEquals(2, db.queryForObject("SELECT occupied_count FROM room WHERE id=10", Integer.class));
            status.setRollbackOnly();
        });
        assertEquals(1, db.queryForObject("SELECT occupied_count FROM room WHERE id=10", Integer.class));
        transaction.executeWithoutResult(status ->
                assertThrows(IllegalStateException.class, () -> locks.changeOccupiedCount(10, 1)));
    }

    @Test
    void occupancyMovesBetweenLockedRoomsAndRollsBackWhenDestinationIsFull() {
        db.update("INSERT INTO room SELECT 12,building_id,'102',floor_no,room_type,capacity,1,status,created_at,updated_at FROM room WHERE id=10");
        var locks = new com.dormitory.modules.room.RoomLocks(org.springframework.jdbc.core.simple.JdbcClient.create(db));
        transaction.executeWithoutResult(status -> {
            locks.lock(java.util.Set.of(10L, 12L));
            locks.changeOccupiedCount(10, -1);
            locks.changeOccupiedCount(12, 1);
        });
        assertEquals(0, db.queryForObject("SELECT occupied_count FROM room WHERE id=10", Integer.class));
        assertEquals(2, db.queryForObject("SELECT occupied_count FROM room WHERE id=12", Integer.class));

        db.update("UPDATE room SET occupied_count=1 WHERE id=10");
        db.update("UPDATE room SET occupied_count=capacity WHERE id=12");
        assertThrows(com.dormitory.exception.BusinessException.class, () ->
            transaction.executeWithoutResult(status -> {
                locks.lock(java.util.Set.of(10L, 12L));
                locks.changeOccupiedCount(10, -1);
                assertEquals(0, db.queryForObject("SELECT occupied_count FROM room WHERE id=10", Integer.class));
                locks.changeOccupiedCount(12, 1);
            }));
        assertEquals(1, db.queryForObject("SELECT occupied_count FROM room WHERE id=10", Integer.class));
        assertEquals(4, db.queryForObject("SELECT occupied_count FROM room WHERE id=12", Integer.class));
    }

    private void assertPage(String mapper, ScopeFilter scope, Map<String, Object> extra) {
        var page = new PageRequest(1L, 1, null, null).toMyBatisPage();
        var params = new java.util.HashMap<String, Object>(extra);
        params.put("page", page);
        params.put("scope", scope);
        var configuration = session.getConfiguration();
        assertTrue(configuration.hasStatement("com.dormitory.modules.visitor.VisitorMapper.lockDuplicate"));
        var rows = session.selectList("com.dormitory.modules." + mapper + ".list", params);
        assertEquals(1L, page.getTotal());
        assertEquals(1, rows.size());
    }
}

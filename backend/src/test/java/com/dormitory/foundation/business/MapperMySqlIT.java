package com.dormitory.foundation.business;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.dormitory.common.ApiIds;
import com.dormitory.common.mapper.StringListJsonTypeHandler;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.config.MyBatisPaginationConfig;
import com.dormitory.foundation.support.*;
import com.dormitory.identity.StudentLockService;
import com.dormitory.security.scope.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.env.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

class MapperMySqlIT {
    private static final LocalDateTime TIME = BusinessTime.parse("2026-12-10 14:30:11.123");
    private static final long ID = Long.MAX_VALUE;
    private static final List<String> IMAGES = List.of("宿舍/引号\"与反斜线\\", "第二张");

    @Test void verifiesMapperAndJdbcAgainstRealMySql() throws Exception {
        String run = UUID.fromString(System.getenv("TEST_DB_RUN_ID")).toString();
        var readEnvironment = environment(false);
        var writeEnvironment = environment(true);
        assertConnectionRejectedBeforeBorrow(readEnvironment);
        var reader = GuardedIntegrationDataSource.forMapper(readEnvironment);
        try (reader; var writer = GuardedIntegrationDataSource.forMapper(writeEnvironment)) {
            var jdbc = new JdbcTemplate(writer);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(writer));
            try {
                verifyPagination(reader);
                verifyMappingAndTransactions(run, jdbc, tx);
                verifyConcurrency(run, jdbc, tx);
            } finally {
                // No whole-table DELETE or DROP; each synthetic row uses this run's immutable UUID.
                for (long id : new long[]{ID, 7, 8, 9}) jdbc.update(MapperSqlScope.DELETE, run, id);
                assertEquals(0, jdbc.queryForObject(MapperSqlScope.COUNT, Integer.class, run));
                System.out.println("MAPPER_RUN_ROWS_VERIFIED_ZERO");
            }
            assertEquals(0, reader.poolState().active());
            assertEquals(0, writer.poolState().active());
            assertTrue(reader.poolState().total() > 0);
            assertTrue(writer.poolState().total() > 0);
            writer.close();
            assertTrue(writer.poolState().closed());
            assertEquals(0, writer.poolState().total());
        }
        assertTrue(reader.poolState().closed());
        assertEquals(0, reader.poolState().total());
        assertThrows(RuntimeException.class, reader::getConnection);
        System.out.println("MAPPER_POOLS_CLOSED");
    }

    private static void assertConnectionRejectedBeforeBorrow(ConfigurableEnvironment env) {
        env.getPropertySources().addFirst(new MapPropertySource("wrong-target", Map.of("TEST_DB_NAME", "dormitory_management")));
        try {
            assertThrows(RuntimeException.class, () -> GuardedIntegrationDataSource.forMapper(env));
        } finally {
            env.getPropertySources().remove("wrong-target");
        }
    }

    private static void verifyPagination(GuardedIntegrationDataSource reader) throws Exception {
        var bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(reader);
        bean.setMapperLocations(new ClassPathResource("mapper/common/ScopeFragments.xml"),
                new ClassPathResource("business-fixtures/ScopedRepairMapper.xml"));
        bean.setPlugins(new MyBatisPaginationConfig().mybatisPlusInterceptor());
        try (var session = Objects.requireNonNull(bean.getObject()).openSession()) {
            var mapper = session.getMapper(BusinessPersistenceTest.ScopedRepairMapper.class);
            assertPage(mapper, ScopeFilter.from(new DataScope.Self(101)), 2, Set.of(1L, 2L));
            assertPage(mapper, ScopeFilter.from(new DataScope.ManagedBuildings(11)), 2, Set.of(1L, 3L));
            assertPage(mapper, ScopeFilter.from(new DataScope.All()), 3, Set.of(1L, 2L, 3L));
            assertPage(mapper, null, 0, Set.of());
            var scope = ScopeFilter.from(new DataScope.Self(101));
            var first = mapper.select(new PageRequest(1L, 1, "createdAt", "ASC").toMyBatisPage(), scope);
            assertEquals(2, first.getTotal()); assertEquals(List.of(1L), first.getRecords());
            var last = mapper.select(new PageRequest(2L, 1, null, null).toMyBatisPage(), scope);
            assertEquals(2, last.getTotal()); assertEquals(List.of(1L), last.getRecords());
            var outside = mapper.select(new PageRequest(99L, 1, null, null).toMyBatisPage(), scope);
            assertEquals(2, outside.getTotal()); assertTrue(outside.getRecords().isEmpty());
        }
        assertThrows(RuntimeException.class, () -> new PageRequest(1L, 101, null, null));
        assertThrows(RuntimeException.class, () -> new PageRequest(0L, 10, null, null));
        assertThrows(RuntimeException.class, () -> new PageRequest(1L, 10, "id; SELECT 1", "ASC"));
        var jdbc = new JdbcTemplate(reader);
        assertEquals(List.of(1L), jdbc.queryForList(MapperSqlScope.FILTER, Long.class, 101L, "SUBMITTED"));
        assertTrue(jdbc.queryForList(MapperSqlScope.FILTER, Long.class, 101L, "SUBMITTED' OR '1'='1").isEmpty());
        try (var c = reader.getConnection()) {
            assertThrows(SQLException.class, () -> c.prepareStatement(MapperSqlScope.DELETE));
        }
        System.out.println("MAPPER_PAGE_SCOPE_ORDER_AND_BINDING_OK");
    }

    private static void assertPage(BusinessPersistenceTest.ScopedRepairMapper mapper, ScopeFilter scope,
                                   long total, Set<Long> ids) {
        var page = mapper.select(new PageRequest(null, null, null, null).toMyBatisPage(), scope);
        assertEquals(total, page.getTotal());
        assertEquals(ids, Set.copyOf(page.getRecords()));
    }

    private static void verifyMappingAndTransactions(String run, JdbcTemplate jdbc, TransactionTemplate tx) {
        var handler = new StringListJsonTypeHandler();
        var beans = new StaticListableBeanFactory(Map.of("jdbc", jdbc));
        var lock = new StudentLockService(beans.getBeanProvider(JdbcOperations.class));
        tx.executeWithoutResult(status -> {
            lock.lockActiveStudents(List.of(101L));
            insert(jdbc, handler, run, ID, IMAGES);
            insert(jdbc, handler, run, 7, null);
            insert(jdbc, handler, run, 8, List.of());
        });
        assertEquals(IMAGES, mapped(jdbc, handler, run, ID));
        assertNull(mapped(jdbc, handler, run, 7));
        assertEquals(List.of(), mapped(jdbc, handler, run, 8));
        assertThrows(org.springframework.dao.DataAccessException.class, () -> tx.executeWithoutResult(status -> {
            assertEquals(1, jdbc.update(MapperSqlScope.UPDATE, run, ID, 0));
            insert(jdbc, handler, run, ID, IMAGES); // primary-key error after the first successful change
        }));
        assertEquals(0, version(jdbc, run, ID));
        tx.executeWithoutResult(status -> {
            assertEquals(1, jdbc.update(MapperSqlScope.DELETE, run, 7));
            status.setRollbackOnly();
        });
        assertNull(mapped(jdbc, handler, run, 7));
        assertEquals(1, jdbc.update(MapperSqlScope.DELETE, run, 8));
        assertEquals(2, jdbc.queryForObject(MapperSqlScope.COUNT, Integer.class, run));
        System.out.println("MAPPER_MAPPING_AND_ROLLBACK_OK");
    }

    private static void insert(JdbcTemplate jdbc, StringListJsonTypeHandler handler, String run, long id,
                               List<String> images) {
        assertEquals(1, jdbc.update(MapperSqlScope.INSERT, s -> {
            s.setString(1, run); s.setLong(2, id); s.setObject(3, TIME);
            if (images == null) s.setNull(4, Types.VARCHAR);
            else handler.setNonNullParameter(s, 4, images, org.apache.ibatis.type.JdbcType.VARCHAR);
        }));
    }

    private static List<String> mapped(JdbcTemplate jdbc, StringListJsonTypeHandler handler, String run, long id) {
        return jdbc.queryForObject(MapperSqlScope.SELECT, (r, row) -> {
            assertEquals(Long.toString(id), ApiIds.format(r.getLong("id")));
            assertEquals("2026-12-10 14:30:11.123", BusinessTime.format(r.getObject("happened_at", LocalDateTime.class)));
            return handler.getNullableResult(r, "image_urls");
        }, run, id);
    }

    private static int version(JdbcTemplate jdbc, String run, long id) {
        return jdbc.queryForObject(MapperSqlScope.SELECT, (r,row) -> r.getInt("version"), run, id);
    }

    private static void verifyConcurrency(String run, JdbcTemplate jdbc, TransactionTemplate tx) throws Exception {
        var sessions = ConcurrentHashMap.<Long>newKeySet();
        var barrier = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        Callable<Integer> contender = () -> tx.execute(status -> {
            sessions.add(jdbc.queryForObject(ScopedSql.CONNECTION_ID, Long.class));
            try { barrier.await(8, TimeUnit.SECONDS); }
            catch (Exception error) { throw new IllegalStateException("MAPPER_BARRIER_FAILED", error); }
            return jdbc.update(MapperSqlScope.UPDATE, run, ID, 0);
        });
        try {
            var a = workers.submit(contender); var b = workers.submit(contender);
            assertEquals(1, a.get(15, TimeUnit.SECONDS) + b.get(15, TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(15, TimeUnit.SECONDS));
        }
        assertEquals(2, sessions.size());
        assertEquals(1, version(jdbc, run, ID));
        System.out.println("MAPPER_TWO_PHYSICAL_SESSIONS_ONE_WINNER");
    }

    private static ConfigurableEnvironment environment(boolean write) {
        var env = new StandardEnvironment();
        env.setActiveProfiles("test-it");
        var password = System.getenv(write ? "TEST_DB_WRITE_PASSWORD" : "TEST_DB_PASSWORD");
        var username = System.getenv(write ? "TEST_DB_WRITE_USERNAME" : "TEST_DB_USERNAME");
        env.getPropertySources().addFirst(new MapPropertySource("mapper-target", Map.of(
                "TEST_DB_PASSWORD", Objects.requireNonNull(password, "Missing role credential"),
                "TEST_DB_USERNAME", Objects.requireNonNull(username, "Missing role account"),
                "smds.it.account-stage", write ? "MAPPER_WRITE" : "MAPPER_READ",
                "smds.it.jdbc-url", "jdbc:mysql://127.0.0.1:3306/" + IntegrationTargetPolicy.MAPPER_DB,
                "spring.sql.init.mode", "never", "spring.flyway.enabled", "false",
                "spring.liquibase.enabled", "false", "spring.autoconfigure.exclude",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration,com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration")));
        return env;
    }
}

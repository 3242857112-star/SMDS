package com.dormitory.foundation.support;

import java.util.*;
import java.sql.SQLException;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.dialects.MySqlDialect;
import com.dormitory.common.page.PageRequest;
import com.dormitory.security.scope.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.*;
import static org.junit.jupiter.api.Assertions.*;

class MapperSqlScopeTest {
    @Test void fixtureApprovalAndTargetCannotBorrowOrCreatePoolDuringPreparation() {
        var keys = List.of("smds.it.phase", "smds.it.enabled", "smds.it.real-authorized");
        var prior = new HashMap<String,String>();
        keys.forEach(key -> prior.put(key,System.getProperty(key)));
        try {
            System.setProperty(keys.get(0),"MAPPER");
            System.setProperty(keys.get(1),"true");
            System.setProperty(keys.get(2),"false");
            var env = new StandardEnvironment();
            env.setActiveProfiles("test-it");
            var data = new HashMap<String,Object>();
            data.put("TEST_DB_NAME",IntegrationTargetPolicy.MAPPER_DB);
            data.put("TEST_DB_HOST","127.0.0.1");
            data.put("TEST_DB_PORT","3306");
            data.put("TEST_DB_USERNAME",IntegrationTargetPolicy.MAPPER_READ);
            data.put("TEST_DB_PASSWORD","synthetic-mapper-gate-only");
            data.put("TEST_DB_RUN_ID","b66660e3-c9e4-4a35-b8b3-daa11805db12");
            data.put("TEST_DB_APPROVAL_ID","SMDS-FOUNDATION-MAPPER-IT");
            data.put("smds.it.account-stage","MAPPER_READ");
            data.put("smds.it.jdbc-url","jdbc:mysql://127.0.0.1:3306/"+IntegrationTargetPolicy.MAPPER_DB);
            data.put("spring.flyway.enabled","false");
            data.put("spring.liquibase.enabled","false");
            data.put("spring.sql.init.mode","never");
            data.put("spring.autoconfigure.exclude",
                    "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration,com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration");
            env.getPropertySources().addFirst(new MapPropertySource("synthetic-mapper-gate",data));
            assertThrows(TestDatabaseGuard.Rejected.class, () -> GuardedIntegrationDataSource.forMapper(env));
            System.setProperty(keys.get(2),"true");
            try (var source = GuardedIntegrationDataSource.forMapper(env)) {
                assertEquals(0,source.poolState().total());
                data.put("TEST_DB_HOST","192.0.2.1");
                assertThrows(TestDatabaseGuard.Rejected.class, source::getConnection);
                assertEquals(0,source.poolState().total());
            }
        } finally {
            prior.forEach((key,value) -> { if (value == null) System.clearProperty(key); else System.setProperty(key,value); });
        }
    }

    @Test void realMapperAndPaginatorGenerateOnlyAdmittedReadShapes() throws Exception {
        var config = new MybatisConfiguration();
        for (String name : List.of("mapper/common/ScopeFragments.xml", "business-fixtures/ScopedRepairMapper.xml")) {
            try (var stream = getClass().getClassLoader().getResourceAsStream(name)) {
                new XMLMapperBuilder(Objects.requireNonNull(stream), config, name, config.getSqlFragments()).parse();
            }
        }
        var query = config.getMappedStatement("com.dormitory.foundation.business.BusinessPersistenceTest$ScopedRepairMapper.select");
        var scopes = Arrays.asList(null, ScopeFilter.from(new DataScope.All()),
                ScopeFilter.from(new DataScope.Self(101)), ScopeFilter.from(new DataScope.ManagedBuildings(11)));
        var pager = new PaginationInnerInterceptor(DbType.MYSQL);
        for (var scope : scopes) {
            var params = new HashMap<String,Object>();
            params.put("scope",scope);
            String sql = query.getBoundSql(params).getSql();
            for (String direction : List.of("ASC","DESC")) {
                var page = new PageRequest(2L, 10, "createdAt", direction).toMyBatisPage();
                String count = pager.autoCountSql(page, sql);
                String list = new MySqlDialect().buildPaginationSql(pager.concatOrderBy(sql,page.orders()),10,10).getDialectSql();
                assertTrue(MapperSqlScope.allows(count,false),count);
                assertTrue(MapperSqlScope.allows(list,false),list);
                assertFalse(MapperSqlScope.allows(list + "; SELECT 1",false));
                assertFalse(MapperSqlScope.allows(list.replace("FROM repair", "FROM dormitory_management.repair"),false));
            }
        }
    }

    @Test void tableGrantsAndRunIsolationFailClosed() throws Exception {
        String user = IntegrationTargetPolicy.MAPPER_READ + "@127.0.0.1";
        String db = IntegrationTargetPolicy.MAPPER_DB;
        var grants = new ArrayList<String>();
        for (String table : List.of("building","repair","room")) grants.add("GRANT SELECT ON " + db + "." + table + " TO " + user);
        MapperSqlScope.verifyGrants("MAPPER_READ", user, grants);
        grants.add("GRANT SELECT ON *.* TO " + user);
        assertThrows(SQLException.class, () -> MapperSqlScope.verifyGrants("MAPPER_READ",user,grants));
        String writer = IntegrationTargetPolicy.MAPPER_WRITE + "@127.0.0.1";
        MapperSqlScope.verifyGrants("MAPPER_WRITE", writer, List.of(
                "GRANT SELECT, INSERT, UPDATE, DELETE ON " + db + ".mapper_probe TO " + writer,
                "GRANT SELECT, UPDATE (`status`) ON " + db + ".sys_user TO " + writer));
        assertFalse(MapperSqlScope.allows("UPDATE sys_user SET status = 'DISABLED' WHERE id=101", true));
        assertFalse(MapperSqlScope.allows(MapperSqlScope.DELETE,false));
        assertFalse(MapperSqlScope.allows("DELETE FROM mapper_probe",true));
        assertThrows(SQLException.class, () -> MapperSqlScope.requireRun(MapperSqlScope.DELETE,Map.of(1,"other"),"approved"));
        MapperSqlScope.requireRun(MapperSqlScope.DELETE,Map.of(1,"approved"),"approved");
    }
}

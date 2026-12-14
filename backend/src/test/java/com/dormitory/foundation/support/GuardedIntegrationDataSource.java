package com.dormitory.foundation.support;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.ConfigurableEnvironment;

/** A always blocks. B/C instantiate a private lazy pool only after immutable target and approval rechecks. */
public final class GuardedIntegrationDataSource implements DataSource, InitializingBean, AutoCloseable {
    private final ConfigurableEnvironment environment;
    private final IntegrationTargetPolicy.Permit permit;
    private final CountingDataSource.Trace trace;
    private final ConnectionFactory factory = new BlockingConnectionFactory();
    private volatile boolean closed;
    private com.zaxxer.hikari.HikariDataSource pool;

    GuardedIntegrationDataSource(ConfigurableEnvironment environment, IntegrationTargetPolicy.Permit permit) {
        this.environment = environment; this.permit = permit;
        this.trace = CountingDataSource.trace();
        trace.event("dataSourceConstructed");
    }
    public static GuardedIntegrationDataSource forAuthentication(ConfigurableEnvironment environment) {
        var permit = TestDatabaseGuard.validateIntegration(environment);
        if (!permit.realExecution() || !IntegrationTargetPolicy.AUTH_DB.equals(permit.database())) {
            TestDatabaseGuard.reject("NOT_AN_AUTHENTICATION_PERMIT");
        }
        return new GuardedIntegrationDataSource(environment, permit);
    }
    public static GuardedIntegrationDataSource forMapper(ConfigurableEnvironment environment) {
        var permit = TestDatabaseGuard.validateIntegration(environment);
        if (!permit.realExecution() || !IntegrationTargetPolicy.MAPPER_DB.equals(permit.database())) {
            TestDatabaseGuard.reject("NOT_A_MAPPER_PERMIT");
        }
        return new GuardedIntegrationDataSource(environment, permit);
    }

    @Override public void afterPropertiesSet() { trace.event("initCallbackCalled"); }
    @Override public Connection getConnection() throws SQLException {
        trace.event("getConnectionCalls");
        TestDatabaseGuard.requireIntegrationExecution(environment);
        if (closed) { TestDatabaseGuard.reject("INTEGRATION_DATASOURCE_CLOSED"); }
        if (!permit.sameAs(TestDatabaseGuard.validateIntegration(environment))) {
            TestDatabaseGuard.reject("INTEGRATION_BORROW_TARGET_CHANGED");
        }
        if (!permit.realExecution()) {
            trace.event("blockingConnectionFactoryCalled");
            return factory.open();
        }
        Connection connection = null;
        try {
            connection = realPool().getConnection();
            RealDatabaseInspector.verify(connection, permit);
            trace.event("realBorrowReturned");
            return ScopedJdbc.wrap(connection, permit);
        } catch (SQLException ex) {
            if (connection != null) { try { connection.close(); } catch (SQLException ignored) { } }
            throw new SQLException("ISOLATED_CONNECTION_REJECTED", ex.getSQLState(), ex.getErrorCode());
        }
    }
    @Override public Connection getConnection(String username, String password) throws SQLException {
        trace.event("getConnectionCalls");
        TestDatabaseGuard.requireIntegrationExecution(environment);
        TestDatabaseGuard.reject("ALTERNATE_CREDENTIALS_NOT_ADMITTED");
        throw new AssertionError("unreachable");
    }
    @Override public <T> T unwrap(Class<T> type) throws SQLException {
        throw new SQLFeatureNotSupportedException("INTEGRATION_UNWRAP_BLOCKED");
    }
    @Override public boolean isWrapperFor(Class<?> type) { return false; }
    @Override public PrintWriter getLogWriter() { return null; }
    @Override public void setLogWriter(PrintWriter writer) throws SQLException {
        throw new SQLFeatureNotSupportedException("INTEGRATION_LOG_WRITER_BLOCKED");
    }
    @Override public void setLoginTimeout(int seconds) throws SQLException {
        throw new SQLFeatureNotSupportedException("INTEGRATION_CONFIGURATION_IMMUTABLE");
    }
    @Override public int getLoginTimeout() { return 0; }
    @Override public Logger getParentLogger() { return Logger.getLogger("smds.test.integration.blocked"); }
    @Override public synchronized void close() {
        closed = true;
        if (pool != null) { pool.close(); }
        trace.event("integrationDataSourceClosed");
    }

    private synchronized com.zaxxer.hikari.HikariDataSource realPool() throws SQLException {
        if (closed) { throw new SQLException("ISOLATED_SOURCE_CLOSED"); }
        if (pool == null) {
            pool = new com.zaxxer.hikari.HikariDataSource();
            permit.configurePool(pool);
            pool.setDataSource(new org.springframework.jdbc.datasource.AbstractDataSource() {
                @Override public Connection getConnection() throws SQLException {
                    // A pool background thread may create a physical connection: recheck approval too.
                    if (closed || !permit.sameAs(TestDatabaseGuard.validateIntegration(environment))) {
                        throw new SQLException("PHYSICAL_TARGET_NOT_APPROVED");
                    }
                    trace.event("driverConnectCalls");
                    Connection c = permit.openPhysical();
                    if (c == null) { throw new SQLException("APPROVED_DRIVER_DECLINED_TARGET"); }
                    trace.event("realConnectionOpened"); return c;
                }
                @Override public Connection getConnection(String u, String p) throws SQLException {
                    throw new SQLException("ALTERNATE_CREDENTIALS_NOT_ADMITTED");
                }
                @Override public String toString() { return "ApprovedPhysicalSource[credentials-redacted]"; }
            });
            trace.event("realPoolConstructed");
        }
        return pool;
    }

    public record PoolState(int total, int active, int idle, boolean closed) { }
    public synchronized PoolState poolState() {
        if (pool == null || pool.isClosed() || pool.getHikariPoolMXBean() == null) {
            return new PoolState(0, 0, 0, closed);
        }
        var m = pool.getHikariPoolMXBean();
        return new PoolState(m.getTotalConnections(), m.getActiveConnections(), m.getIdleConnections(), closed);
    }

    private interface ConnectionFactory { Connection open() throws SQLException; }
    private static final class BlockingConnectionFactory implements ConnectionFactory {
        @Override public Connection open() throws SQLException {
            throw new SQLFeatureNotSupportedException("REAL_CONNECTION_NOT_IMPLEMENTED", "08001");
        }
    }
}

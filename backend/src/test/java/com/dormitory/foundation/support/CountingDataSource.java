package com.dormitory.foundation.support;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverPropertyInfo;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;

/** No delegate, no network, no credentials. This class exists only on the test classpath. */
public class CountingDataSource implements DataSource, InitializingBean {
    private static final ThreadLocal<Trace> CURRENT = ThreadLocal.withInitial(Trace::new);
    private static final AtomicReference<Trace> TRIPWIRE_TRACE = new AtomicReference<>();
    private final Trace trace;

    public CountingDataSource(Trace trace) {
        this.trace = trace;
        trace.event("dataSourceConstructed");
    }

    public static Trace trace() { return CURRENT.get(); }
    public static Trace reset() { Trace t = new Trace(); CURRENT.set(t); return t; }
    public static void tripwireTrace(Trace t) { TRIPWIRE_TRACE.set(t); }

    public static CountingDataSource tripwireSource(Trace trace) {
        return new CountingDataSource(trace) {
            @Override public Connection getConnection() throws SQLException {
                trace.event("getConnectionCalls");
                return new TripwireDriver().connect("jdbc:tripwire:control", new Properties());
            }
        };
    }

    @Override public void afterPropertiesSet() { trace.event("initCallbackCalled"); }
    @Override public Connection getConnection() throws SQLException {
        trace.event("getConnectionCalls");
        throw new SQLException("BATCH_1A_CONNECTION_BLOCKED", "08001");
    }
    @Override public Connection getConnection(String username, String password) throws SQLException {
        return getConnection();
    }
    @Override public PrintWriter getLogWriter() { return null; }
    @Override public void setLogWriter(PrintWriter writer) { }
    @Override public void setLoginTimeout(int seconds) { }
    @Override public int getLoginTimeout() { return 0; }
    @Override public Logger getParentLogger() { return Logger.getLogger("smds.test.blocked"); }
    @Override public <T> T unwrap(Class<T> type) throws SQLException {
        throw new SQLFeatureNotSupportedException("UNWRAP_BLOCKED");
    }
    @Override public boolean isWrapperFor(Class<?> type) { return false; }

    public static final class Trace {
        private final java.util.Map<String, AtomicInteger> counts = new java.util.concurrent.ConcurrentHashMap<>();
        private final List<String> events = new CopyOnWriteArrayList<>();
        private volatile String rejection;
        public void event(String name) {
            counts.computeIfAbsent(name, ignored -> new AtomicInteger()).incrementAndGet();
            events.add(name);
        }
        public int count(String name) { return counts.getOrDefault(name, new AtomicInteger()).get(); }
        public List<String> events() { return List.copyOf(events); }
        public String rejection() { return rejection; }
        public void reject(String reason) { rejection = reason; event("guardRejected"); }
        public String summary() {
            return "guardEntered=" + count("guardEntered") + ",guardRejected=" + count("guardRejected")
                    + ",delegateFactoryCalled=" + count("delegateFactoryCalled")
                    + ",dataSourceConstructed=" + count("dataSourceConstructed")
                    + ",initCallbackCalled=" + count("initCallbackCalled")
                    + ",getConnectionCalls=" + count("getConnectionCalls")
                    + ",driverConnectCalls=" + count("driverConnectCalls")
                    + ",runnerEntered=" + count("runnerEntered");
        }
    }

    /** Explicitly selected only by the Hikari positive control. Never accepts MySQL URLs. */
    public static final class TripwireDriver implements Driver {
        @Override public boolean acceptsURL(String url) { return url != null && url.startsWith("jdbc:tripwire:"); }
        @Override public Connection connect(String url, Properties properties) throws SQLException {
            if (!acceptsURL(url)) { return null; }
            Trace t = TRIPWIRE_TRACE.get();
            if (t == null) { throw new SQLException("TRIPWIRE_NOT_ARMED"); }
            t.event("driverConnectCalls");
            throw new SQLException("TRIPWIRE_INTENTIONALLY_BLOCKED", "08001");
        }
        @Override public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) { return new DriverPropertyInfo[0]; }
        @Override public int getMajorVersion() { return 1; }
        @Override public int getMinorVersion() { return 0; }
        @Override public boolean jdbcCompliant() { return false; }
        @Override public Logger getParentLogger() { return Logger.getLogger("smds.test.tripwire"); }
    }
}

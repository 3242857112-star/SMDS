package com.dormitory.foundation.support;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

/** Connection/statement/result-set wrapping prevents ordinary JDBC escape and cross-schema SQL. */
public final class ScopedJdbc {
    private ScopedJdbc() { }
    public static Connection wrap(Connection raw, IntegrationTargetPolicy.Permit permit) {
        Connection[] self = new Connection[1];
        self[0] = (Connection) Proxy.newProxyInstance(ScopedJdbc.class.getClassLoader(), new Class<?>[]{Connection.class}, (p,m,a) -> {
            String n = m.getName();
            if (n.equals("toString")) { return "ScopedConnection[redacted]"; }
            if (n.equals("unwrap")) { throw new SQLException("JDBC_UNWRAP_BLOCKED"); }
            if (n.equals("isWrapperFor")) { return false; }
            if (n.equals("getMetaData") && permit.candidateStage().equals("MAPPER_WRITE")) {
                return Proxy.newProxyInstance(ScopedJdbc.class.getClassLoader(),
                        new Class<?>[]{java.sql.DatabaseMetaData.class}, (proxy, metadataMethod, parameters) -> {
                            if (metadataMethod.getName().equals("getDatabaseProductName")) return raw.getMetaData().getDatabaseProductName();
                            throw new SQLException("JDBC_METADATA_METHOD_BLOCKED");
                        });
            }
            if (n.equals("getMetaData") || n.equals("prepareCall") || n.equals("nativeSQL") || n.equals("setSchema")
                    || n.equals("setClientInfo") || n.equals("abort")) { throw new SQLException("JDBC_ESCAPE_BLOCKED"); }
            if (n.equals("setCatalog") && !permit.database().equals(a[0])) { throw new SQLException("CATALOG_CHANGE_BLOCKED"); }
            if (n.equals("setReadOnly") && permit.readOnly() && Boolean.FALSE.equals(a[0])) {
                throw new SQLException("B_ACCOUNT_IS_READ_ONLY");
            }
            if (n.equals("prepareStatement")) {
                String sql = (String)a[0]; ScopedSql.check(sql, permit.candidateStage());
                return statement((Statement) invoke(raw,m,a), sql, self[0], permit);
            }
            if (n.equals("createStatement")) { return statement((Statement)invoke(raw,m,a), null, self[0], permit); }
            return invoke(raw,m,a);
        });
        return self[0];
    }
    private static Object statement(Statement raw, String preparedSql, Connection owner, IntegrationTargetPolicy.Permit permit) {
        Map<Integer,Object> parameters = new HashMap<>();
        Statement[] self = new Statement[1];
        Class<?> api = preparedSql == null ? Statement.class : PreparedStatement.class;
        self[0] = (Statement) Proxy.newProxyInstance(ScopedJdbc.class.getClassLoader(), new Class<?>[]{api}, (p,m,a) -> {
            String n = m.getName();
            if (n.equals("toString")) { return "ScopedStatement[redacted]"; }
            if (n.equals("unwrap")) { throw new SQLException("JDBC_UNWRAP_BLOCKED"); }
            if (n.equals("isWrapperFor")) { return false; }
            if (n.equals("getConnection")) { return owner; }
            if (n.equals("addBatch") || n.equals("executeBatch") || n.equals("executeLargeBatch")) { throw new SQLException("BATCH_SQL_NOT_APPROVED"); }
            if (preparedSql != null && n.startsWith("set") && a != null && a.length >= 2 && a[0] instanceof Integer index) {
                parameters.put(index, n.equals("setNull") ? null : a[1]);
            }
            if (n.equals("clearParameters")) { parameters.clear(); }
            if (n.startsWith("execute")) {
                String sql = preparedSql == null && a != null && a.length > 0 && a[0] instanceof String ? (String)a[0] : preparedSql;
                if (sql == null || (preparedSql != null && a != null && a.length > 0 && a[0] instanceof String)) {
                    throw new SQLException("STATEMENT_SQL_OVERRIDE_BLOCKED");
                }
                ScopedSql.check(sql, permit.candidateStage()); ScopedSql.checkParameters(sql, parameters, permit.runId());
                if (IntegrationTargetPolicy.MAPPER_DB.equals(permit.database())) {
                    MapperSqlScope.requireRun(sql, parameters, permit.runId());
                }
                if (java.util.Set.of(ScopedSql.GLOBAL, ScopedSql.SCHEMA, ScopedSql.TABLES, ScopedSql.COLUMNS).contains(sql)
                        && !RealDatabaseInspector.grantee(permit.account()).equals(parameters.get(1))) {
                    throw new SQLException("ACCOUNT_METADATA_SCOPE_MISMATCH");
                }
                CountingDataSource.trace().event("approvedStatementExecuted");
            }
            Object value = invoke(raw,m,a);
            return value instanceof ResultSet rs ? resultSet(rs, self[0]) : value;
        });
        return self[0];
    }
    private static ResultSet resultSet(ResultSet raw, Statement owner) {
        return (ResultSet)Proxy.newProxyInstance(ScopedJdbc.class.getClassLoader(), new Class<?>[]{ResultSet.class}, (p,m,a) -> {
            if (m.getName().equals("toString")) { return "ScopedResultSet[redacted]"; }
            if (m.getName().equals("getStatement")) { return owner; }
            if (m.getName().equals("isWrapperFor")) { return false; }
            if (m.getName().equals("unwrap") || m.getName().startsWith("update") || m.getName().equals("deleteRow")
                    || m.getName().equals("insertRow")) { throw new SQLException("RESULTSET_MUTATION_OR_UNWRAP_BLOCKED"); }
            return invoke(raw,m,a);
        });
    }
    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try { return method.invoke(target,args); }
        catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof SQLException sql) {
                throw new SQLException("SCOPED_DATABASE_OPERATION_FAILED", sql.getSQLState(), sql.getErrorCode());
            }
            throw ex.getCause();
        }
    }
}

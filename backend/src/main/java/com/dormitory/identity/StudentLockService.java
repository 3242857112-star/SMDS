package com.dormitory.identity;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.TreeSet;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class StudentLockService {
    private final ObjectProvider<JdbcOperations> jdbc;

    public StudentLockService(ObjectProvider<JdbcOperations> jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void lockActiveStudents(Collection<Long> studentIds) {
        WriteChecks.requireWriteTransaction();
        var ids = new TreeSet<Long>();
        for (Long id : studentIds) {
            if (id == null || id <= 0) throw new BusinessException(HttpStatus.BAD_REQUEST, "学生编号无效");
            ids.add(id);
        }
        for (Long id : ids) {
            if (!lockStudentAndCheckActive(id)) {
                throw new BusinessException(HttpStatus.CONFLICT, "学生状态不允许此操作");
            }
        }
    }

    /** Historical commands may lock an inactive student, then apply their own state rules. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean lockStudentAndCheckActive(long id) {
        WriteChecks.requireWriteTransaction();
        if (id <= 0) throw new BusinessException(HttpStatus.BAD_REQUEST, "学生编号无效");
        var operations = jdbc.getIfAvailable();
        if (operations == null) throw new DataAccessResourceFailureException("Identity database unavailable");
        return Boolean.TRUE.equals(operations.execute((ConnectionCallback<Boolean>) connection -> {
            String database = connection.getMetaData().getDatabaseProductName();
            if (database.equals("MySQL")) {
                String catalog = connection.getCatalog();
                if (catalog == null || catalog.length() > 64) throw new SQLException("Student lock database unavailable");
                String key = "smds:student:" + java.util.UUID.nameUUIDFromBytes(
                        (catalog + ":" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                acquire(connection, key);
                return isActive(connection, id, "FOR SHARE");
            }
            if (database.equals("H2")) return isActive(connection, id, "FOR UPDATE");
            throw new SQLException("Unsupported database for student locks");
        }));
    }

    private static boolean isActive(Connection connection, long id, String lockClause) throws SQLException {
        try (var query = connection.prepareStatement("SELECT role, status FROM sys_user WHERE id = ? " + lockClause)) {
            query.setLong(1, id);
            try (var row = query.executeQuery()) {
                return row.next() && "STUDENT".equals(row.getString(1)) && "ACTIVE".equals(row.getString(2));
            }
        }
    }

    static void acquire(Connection connection, String key) throws SQLException {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Student lock requires transaction synchronization");
        }
        TransactionSynchronization sync = new TransactionSynchronization() {
            @Override
            public int getOrder() { return DataSourceUtils.CONNECTION_SYNCHRONIZATION_ORDER - 1; }

            @Override
            public void afterCompletion(int status) {
                try (var release = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                    release.setString(1, key);
                    try (var row = release.executeQuery()) {
                        if (!row.next() || row.getInt(1) != 1) throw new SQLException("Student lock was not released");
                    }
                } catch (SQLException | RuntimeException error) {
                    discard(connection, error);
                    LoggerFactory.getLogger(StudentLockService.class).error("Student lock connection discarded after release failure");
                }
            }
        };
        try (var query = connection.prepareStatement("SELECT GET_LOCK(?, 5)")) {
            query.setString(1, key);
            try (var row = query.executeQuery()) {
                if (!row.next()) throw new SQLException("Missing student lock result");
                int result = row.getInt(1);
                if (row.wasNull()) throw new SQLException("MySQL student lock failed");
                if (result == 0) throw new BusinessException(HttpStatus.CONFLICT, "学生记录正在处理，请稍后再试");
                if (result != 1) throw new SQLException("Invalid student lock result");
            }
            TransactionSynchronizationManager.registerSynchronization(sync);
        } catch (SQLException error) {
            discard(connection, error);
            throw error;
        } catch (RuntimeException error) {
            if (!(error instanceof BusinessException)) discard(connection, error);
            throw error;
        }
    }

    private static void discard(Connection connection, Exception original) {
        try {
            connection.abort(Runnable::run);
        } catch (SQLException | RuntimeException abort) {
            original.addSuppressed(abort);
            try {
                var physical = connection.unwrap(Connection.class);
                physical.close();
            } catch (SQLException | RuntimeException fallback) {
                original.addSuppressed(fallback);
                LoggerFactory.getLogger(StudentLockService.class).error("Student lock connection could not be aborted");
            }
        }
    }
}

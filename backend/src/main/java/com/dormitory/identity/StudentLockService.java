package com.dormitory.identity;

import java.util.Collection;
import java.util.TreeSet;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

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
        var operations = jdbc.getIfAvailable();
        if (operations == null) throw new DataAccessResourceFailureException("Identity database unavailable");
        for (Long id : ids) {
            var identities = operations.query("SELECT role, status FROM sys_user WHERE id = ? FOR UPDATE",
                    (row, index) -> "STUDENT".equals(row.getString("role"))
                            && "ACTIVE".equals(row.getString("status")), id);
            if (identities.size() != 1 || !identities.get(0)) {
                throw new BusinessException(HttpStatus.CONFLICT, "学生状态不允许此操作");
            }
        }
    }
}

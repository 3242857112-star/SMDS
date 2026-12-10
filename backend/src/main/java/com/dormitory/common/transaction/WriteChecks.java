package com.dormitory.common.transaction;

import com.dormitory.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class WriteChecks {
    private WriteChecks() {}

    public static void requireWriteTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("A read/write transaction is required");
        }
    }

    public static void exactlyOne(int affected) {
        if (affected == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "资源已变化，请刷新后重试");
        }
        if (affected != 1) {
            throw new IllegalStateException("Unexpected number of updated rows");
        }
    }
}

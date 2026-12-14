package com.dormitory.identity;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentNamedLockTest {
    @Test void twoSessionsContendAndRollbackReleasesBeforeTheNextOwner() throws Exception {
        var mutex = new Semaphore(1);
        var locked = new CountDownLatch(1);
        var attempting = new CountDownLatch(1);
        var first = session(mutex, null);
        var second = session(mutex, attempting);
        var executor = Executors.newSingleThreadExecutor();
        TransactionSynchronizationManager.initSynchronization();
        try {
            StudentLockService.acquire(first, "fixture-key");
            locked.countDown();
            var competitor = executor.submit(() -> {
                if (!locked.await(3, TimeUnit.SECONDS)) throw new AssertionError("First owner never acquired");
                TransactionSynchronizationManager.initSynchronization();
                try {
                    StudentLockService.acquire(second, "fixture-key");
                    complete(TransactionSynchronization.STATUS_COMMITTED);
                    return true;
                } finally {
                    TransactionSynchronizationManager.clearSynchronization();
                }
            });
            assertTrue(attempting.await(3,TimeUnit.SECONDS));
            assertFalse(competitor.isDone());
            complete(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertTrue(competitor.get(3,TimeUnit.SECONDS));
            assertEquals(1, mutex.availablePermits());
            verify(first).prepareStatement("SELECT RELEASE_LOCK(?)");
            verify(second).prepareStatement("SELECT RELEASE_LOCK(?)");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            executor.shutdownNow();
        }
    }

    @Test void releaseFailureAbortsTheSessionRatherThanReturningItsLockToThePool() throws Exception {
        var connection = session(new Semaphore(1), null);
        when(connection.prepareStatement("SELECT RELEASE_LOCK(?)")).thenThrow(new SQLException("Disconnect"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            StudentLockService.acquire(connection,"fixture-key");
            complete(TransactionSynchronization.STATUS_ROLLED_BACK);
            verify(connection).abort(any(Executor.class));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static void complete(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
    }

    private static Connection session(Semaphore mutex, CountDownLatch attempting) throws Exception {
        var connection=mock(Connection.class);
        var acquire=mock(PreparedStatement.class);
        var release=mock(PreparedStatement.class);
        var acquired=mock(ResultSet.class);
        var released=mock(ResultSet.class);
        when(connection.prepareStatement("SELECT GET_LOCK(?, 5)")).thenReturn(acquire);
        when(connection.prepareStatement("SELECT RELEASE_LOCK(?)")).thenReturn(release);
        when(acquire.executeQuery()).thenAnswer(call -> {
            if (attempting != null) attempting.countDown();
            boolean obtained=mutex.tryAcquire(3,TimeUnit.SECONDS);
            when(acquired.getInt(1)).thenReturn(obtained ? 1 : 0);
            return acquired;
        });
        when(release.executeQuery()).thenAnswer(call -> {
            mutex.release();
            return released;
        });
        when(acquired.next()).thenReturn(true);
        when(released.next()).thenReturn(true);
        when(released.getInt(1)).thenReturn(1);
        return connection;
    }
}

package com.dormitory.modules.accommodation;

import com.dormitory.exception.BusinessException;
import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccommodationCommandsTest {
    private final AccommodationRepository repository = mock(AccommodationRepository.class);
    private final AccommodationDependencies dependencies = mock(AccommodationDependencies.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final AccommodationCommands commands = new AccommodationCommands(repository, dependencies, transaction);
    private final AccommodationAccess.Actor manager = new AccommodationAccess.Actor(
            7, AccommodationAccess.Role.DORM_MANAGER);

    @BeforeEach
    void setUp() {
        when(transaction.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(new SimpleTransactionStatus());
        });
        var source = new Accommodation(11L, 2, 3, 1, LocalDateTime.of(2026, 1, 1, 0, 0),
                null, Accommodation.Status.ACTIVE, 7);
        when(repository.find(manager, 11)).thenReturn(Optional.of(source));
        when(repository.close(any())).thenReturn(true);
        when(repository.insert(any())).thenAnswer(invocation -> {
            Accommodation row = invocation.getArgument(0);
            return new Accommodation(12L, row.studentId(), row.roomId(), row.bedNo(),
                    row.checkInAt(), null, row.status(), row.operatorId());
        });
    }

    @Test
    void sameRoomBedChangePreservesCountAndLinksHistory() {
        when(dependencies.lockRooms(Set.of(3L))).thenReturn(
                Map.of(3L, new AccommodationDependencies.Room(7, 2, 2, true)));

        var row = commands.transfer(manager, 11, 3, 2, "换床");

        assertEquals(2, row.bedNo());
        verify(dependencies).requireNoInsideVisitors(2, 3);
        verify(dependencies, never()).changeOccupiedCount(anyLong(), anyInt());
        var log = ArgumentCaptor.forClass(AccommodationLog.class);
        verify(repository).append(log.capture());
        assertEquals(Long.valueOf(11L), log.getValue().sourceAccommodationId());
        assertEquals(AccommodationLog.Action.TRANSFER, log.getValue().action());
    }

    @Test
    void crossRoomTransferMovesCountsAfterClosingOriginalRecord() {
        when(dependencies.lockRooms(Set.of(3L, 4L))).thenReturn(Map.of(
                3L, new AccommodationDependencies.Room(7, 2, 1, true),
                4L, new AccommodationDependencies.Room(7, 2, 0, true)));

        commands.transfer(manager, 11, 4, 1, "调宿");

        var ordered = inOrder(dependencies, repository);
        ordered.verify(dependencies).requireNoInsideVisitors(2, 3);
        ordered.verify(repository).close(any());
        ordered.verify(dependencies).cancelPendingVisitors(11, 2, 3, LocalDateTime.of(2026, 1, 1, 0, 0), "原住宿已变更");
        ordered.verify(repository).insert(any());
        ordered.verify(dependencies).changeOccupiedCount(3, -1);
        ordered.verify(dependencies).changeOccupiedCount(4, 1);
        ordered.verify(repository).append(any());
    }

    @Test
    void cancellationFailureStopsTransferBeforeCreatingReplacement() {
        when(dependencies.lockRooms(Set.of(3L, 4L))).thenReturn(Map.of(
                3L, new AccommodationDependencies.Room(7, 2, 1, true),
                4L, new AccommodationDependencies.Room(7, 2, 0, true)));
        org.mockito.Mockito.doThrow(new BusinessException(org.springframework.http.HttpStatus.CONFLICT, "取消冲突"))
                .when(dependencies).cancelPendingVisitors(11, 2, 3, LocalDateTime.of(2026, 1, 1, 0, 0), "原住宿已变更");

        assertEquals(409, assertThrows(BusinessException.class,
                () -> commands.transfer(manager, 11, 4, 1, "调宿")).getStatus().value());

        verify(repository, never()).insert(any());
        verify(repository, never()).append(any());
        verify(dependencies, never()).changeOccupiedCount(anyLong(), anyInt());
    }

    @Test
    void occupiedDestinationLeavesOriginalAccommodationAndCountsUntouched() {
        when(dependencies.lockRooms(Set.of(3L))).thenReturn(
                Map.of(3L, new AccommodationDependencies.Room(7, 2, 2, true)));
        when(repository.occupied(3, 2)).thenReturn(true);

        assertEquals(409, assertThrows(BusinessException.class,
                () -> commands.transfer(manager, 11, 3, 2, "换床")).getStatus().value());
        verify(repository, never()).close(any());
        verify(repository, never()).insert(any());
        verify(repository, never()).append(any());
        verify(dependencies, never()).changeOccupiedCount(anyLong(), anyInt());
    }
}

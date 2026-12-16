package com.dormitory.modules.room;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.common.page.PageRequest;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.visitor.VisitorLifecycleService;
import com.dormitory.security.scope.ResourceAccessService;
import com.dormitory.security.scope.ScopeFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RoomCourseTest {
    @Test void cannotSetCapacityBelowHighestOccupiedBed() {
        var mapper = mock(RoomMapper.class);
        var locks = mock(RoomLocks.class);
        var service = new RoomService(mapper, locks, mock(ResourceAccessService.class),
                mock(VisitorLifecycleService.class));
        when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L, new RoomLocks.Room(4, 1, 2, 4, 1, true, true)));
        when(mapper.largestActiveBed(4L)).thenReturn(4);
        var error = assertThrows(BusinessException.class,
                () -> service.update("4", new RoomInput("401", 4, "STANDARD", 2)));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(mapper, never()).update(any());
    }
    @Test void failedRoomUpdateRollsBackPendingVisitorCancellation() {
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:roomrollback;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.execute("CREATE TABLE room_probe(status VARCHAR(20))");
        jdbc.execute("CREATE TABLE visitor_probe(status VARCHAR(20))");
        jdbc.update("INSERT INTO room_probe VALUES ('AVAILABLE')");
        jdbc.update("INSERT INTO visitor_probe VALUES ('REGISTERED')");
        try {
            var mapper = mock(RoomMapper.class);
            var locks = mock(RoomLocks.class);
            var visitors = mock(VisitorLifecycleService.class);
            var service = new RoomService(mapper, locks, mock(ResourceAccessService.class), visitors);
            when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L, new RoomLocks.Room(4, 1, 2, 4, 0, true, true)));
            var now = java.time.LocalDateTime.now();
            when(mapper.detail(4)).thenReturn(new RoomMapper.Row(4, 1, 2, "A", "401", 4,
                    "STANDARD", 4, 0, "AVAILABLE", now, now));
            when(visitors.cancelRegisteredForRoom(4, "房间停用"))
                    .thenAnswer(call -> {
                        int updated = jdbc.update("UPDATE visitor_probe SET status='CANCELLED'");
                        assertEquals(1, updated);
                        assertEquals("CANCELLED",
                                jdbc.queryForObject("SELECT status FROM visitor_probe", String.class));
                        return updated;
                    });
            when(mapper.status(eq(4L), eq("DISABLED"), any())).thenAnswer(call -> {
                int updated = jdbc.update("UPDATE room_probe SET status='DISABLED'");
                assertEquals(1, updated);
                assertEquals("DISABLED",
                        jdbc.queryForObject("SELECT status FROM room_probe", String.class));
                return 0;
            });
            var tx = new org.springframework.transaction.support.TransactionTemplate(
                    new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
            assertThrows(BusinessException.class, () ->
                    tx.executeWithoutResult(status -> service.changeStatus("4", "DISABLED")));
            var writes = inOrder(visitors, mapper);
            writes.verify(visitors).cancelRegisteredForRoom(4, "房间停用");
            writes.verify(mapper).status(eq(4L), eq("DISABLED"), any());
            assertEquals("AVAILABLE", jdbc.queryForObject("SELECT status FROM room_probe", String.class));
            assertEquals("REGISTERED", jdbc.queryForObject("SELECT status FROM visitor_probe", String.class));
        } finally {
            jdbc.execute("SHUTDOWN");
        }
    }

    @Test void listRejectsIllegalBuildingId() {
        var mapper = mock(RoomMapper.class);
        var service = new RoomService(mapper, mock(RoomLocks.class),
                mock(ResourceAccessService.class), mock(VisitorLifecycleService.class));
        var error = assertThrows(BusinessException.class,
                () -> service.list(new PageRequest(null, null, null, null), "abc"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verify(mapper, never()).list(any(), any(), any());
    }

    @Test void cannotSetCapacityBelowOccupiedCount() {
        var mapper = mock(RoomMapper.class);
        var locks = mock(RoomLocks.class);
        var service = new RoomService(mapper, locks,
                mock(ResourceAccessService.class), mock(VisitorLifecycleService.class));
        when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L, new RoomLocks.Room(4, 1, 2, 4, 3, true, true)));
        when(mapper.largestActiveBed(4L)).thenReturn(0);
        var error = assertThrows(BusinessException.class,
                () -> service.update("4", new RoomInput("401", 4, "STANDARD", 2)));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(mapper, never()).update(any());
    }

    @Test void detailAndListAgreeOnRoomState() {
        var mapper = mock(RoomMapper.class);
        var access = mock(ResourceAccessService.class);
        var service = new RoomService(mapper, mock(RoomLocks.class), access,
                mock(VisitorLifecycleService.class));
        when(access.filter()).thenReturn(new ScopeFilter(true, null, null));
        var now = LocalDateTime.of(2026, 1, 1, 0, 0);
        var row = new RoomMapper.Row(4, 1, 2, "A栋", "401", 4, "STANDARD", 4, 2,
                "MAINTENANCE", now, now);
        when(mapper.detail(4)).thenReturn(row);
        var page = new Page<RoomMapper.Row>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(mapper.list(any(), any(), any())).thenReturn(page);

        var detail = service.detail("4");
        var listed = service.list(new PageRequest(null, null, null, null), null).records().get(0);
        assertEquals(detail.status(), listed.status());
        assertEquals(detail.occupiedCount(), listed.occupiedCount());
        assertEquals(detail.capacity(), listed.capacity());
    }

    @Test void cannotDisableRoomWithActiveOccupancy() {
        var mapper = mock(RoomMapper.class);
        var locks = mock(RoomLocks.class);
        var visitors = mock(VisitorLifecycleService.class);
        var service = new RoomService(mapper, locks, mock(ResourceAccessService.class), visitors);
        when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L, new RoomLocks.Room(4, 1, 2, 4, 2, true, true)));
        var now = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(mapper.detail(4)).thenReturn(new RoomMapper.Row(4, 1, 2, "A栋", "401", 4, "STANDARD", 4, 2,
                "AVAILABLE", now, now));
        var error = assertThrows(BusinessException.class, () -> service.changeStatus("4", "DISABLED"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(visitors, never()).cancelRegisteredForRoom(anyLong(), anyString());
        verify(mapper, never()).status(anyLong(), anyString(), any());
    }

    @Test void cannotUpdateRoomWhenBuildingDisabled() {
        var mapper = mock(RoomMapper.class);
        var locks = mock(RoomLocks.class);
        var service = new RoomService(mapper, locks, mock(ResourceAccessService.class),
                mock(VisitorLifecycleService.class));
        when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L, new RoomLocks.Room(4, 1, 2, 4, 0, false, true)));
        var error = assertThrows(BusinessException.class,
                () -> service.update("4", new RoomInput("401", 4, "STANDARD", 4)));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(mapper, never()).update(any());
    }
}

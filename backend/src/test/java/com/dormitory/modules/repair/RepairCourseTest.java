package com.dormitory.modules.repair;

import java.time.LocalDateTime;
import java.util.Map;
import com.dormitory.exception.BusinessException;
import com.dormitory.exception.GlobalExceptionHandler;
import com.dormitory.identity.Role;
import com.dormitory.identity.StudentLockService;
import com.dormitory.identity.UserStatus;
import com.dormitory.modules.accommodation.ActiveResidence;
import com.dormitory.modules.room.RoomLocks;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.CurrentUserSnapshot;
import com.dormitory.security.scope.ResourceAccessService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RepairCourseTest {
    @Test void invalidRequestCannotReachRepairService() throws Exception {
        var service = mock(RepairService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new RepairController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/repairs").contentType("application/json")
                .content("{\"category\":\"WATER\",\"title\":\" \",\"description\":\"Synthetic\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void createRejectsUnknownCategoryBlankTextAndTooManyImages() throws Exception {
        var service = mock(RepairService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new RepairController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        String[] bodies = {
                "{\"category\":\"FOO\",\"title\":\"title\",\"description\":\"desc\"}",
                "{\"category\":\"WATER\",\"title\":\"title\",\"description\":\"   \"}",
                "{\"category\":\"WATER\",\"title\":\"title\",\"description\":\"desc\","
                        + "\"imageUrls\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]}",
                "{\"category\":\"WATER\",\"title\":\"title\",\"description\":\"desc\",\"imageUrls\":[\"ok\",\"  \"]}"
        };
        for (String body : bodies) {
            mvc.perform(post("/api/repairs").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test void commandRejectsBlankNoteMissingAndOutOfRangeVersion() throws Exception {
        var service = mock(RepairService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new RepairController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        String[] bodies = {
                "{\"version\":0,\"note\":\"  \"}",
                "{\"note\":\"note\"}",
                "{\"version\":-1,\"note\":\"note\"}",
                "{\"version\":4294967296,\"note\":\"note\"}"
        };
        for (String body : bodies) {
            mvc.perform(post("/api/repairs/1/actions/start").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test void managerStartAssignsHandlerAndAppendsTrimmedAudit() {
        var submitted = row(RepairMapper.Status.SUBMITTED, 0L, null, null);
        var fakes = fakes(submitted, 2L, Role.DORM_MANAGER);
        var processing = row(RepairMapper.Status.PROCESSING, 1L, 2L, PAST);
        when(fakes.mapper.detail(1L)).thenReturn(submitted, processing);
        when(fakes.mapper.transition(any())).thenReturn(1);
        when(fakes.mapper.append(any())).thenReturn(1);

        var view = fakes.service.apply("1", RepairService.Action.START, new RepairController.Command(0L, "  accepted  "));

        var change = ArgumentCaptor.forClass(RepairMapper.Change.class);
        var event = ArgumentCaptor.forClass(RepairMapper.Event.class);
        verify(fakes.mapper).transition(change.capture());
        verify(fakes.mapper).append(event.capture());
        assertEquals(2L, change.getValue().handler());
        assertNotNull(change.getValue().processed());
        assertNull(change.getValue().completed());
        assertEquals(RepairService.Action.START.name(), event.getValue().action());
        assertEquals("accepted", event.getValue().note());
        assertEquals(RepairMapper.Status.PROCESSING, view.status());
    }

    @Test void ownerConfirmCompletesRepairAndRejectsStaleOrWrongState() {
        var pending = row(RepairMapper.Status.PENDING_CONFIRM, 2L, 2L, PAST);
        var fakes = fakes(pending, 4L, Role.STUDENT);
        when(fakes.mapper.detail(1L)).thenReturn(pending, row(RepairMapper.Status.COMPLETED, 3L, 2L, PAST));
        when(fakes.mapper.transition(any())).thenReturn(1);
        when(fakes.mapper.append(any())).thenReturn(1);

        var view = fakes.service.apply("1", RepairService.Action.CONFIRM, new RepairController.Command(2L, "confirmed"));
        var change = ArgumentCaptor.forClass(RepairMapper.Change.class);
        verify(fakes.mapper).transition(change.capture());
        assertNotNull(change.getValue().completed());
        assertEquals(RepairMapper.Status.COMPLETED, view.status());

        var stale = assertThrows(BusinessException.class,
                () -> fakes.service.apply("1", RepairService.Action.CONFIRM, new RepairController.Command(1L, "retry")));
        assertEquals(409, stale.getStatus().value());
        assertTrue(stale.getMessage().contains("刷新"));
        verify(fakes.mapper, times(1)).transition(any());

        var processing = row(RepairMapper.Status.PROCESSING, 1L, 2L, PAST);
        var late = fakes(processing, 4L, Role.STUDENT);
        var wrongState = assertThrows(BusinessException.class,
                () -> late.service.apply("1", RepairService.Action.CONFIRM, new RepairController.Command(1L, "confirm")));
        assertEquals(409, wrongState.getStatus().value());
        assertTrue(wrongState.getMessage().contains("状态"));
        verify(late.mapper, never()).transition(any());
    }

    @Test void studentCannotStartAndOutOfScopeManagerCannotWrite() {
        var submitted = row(RepairMapper.Status.SUBMITTED, 0L, null, null);
        var student = fakes(submitted, 4L, Role.STUDENT);
        var forbidden = assertThrows(BusinessException.class,
                () -> student.service.apply("1", RepairService.Action.START, new RepairController.Command(0L, "self")));
        assertEquals(403, forbidden.getStatus().value());
        verify(student.mapper, never()).transition(any());

        var outsider = fakes(submitted, 3L, Role.DORM_MANAGER);
        doThrow(new BusinessException(org.springframework.http.HttpStatus.FORBIDDEN, "out of scope"))
                .when(outsider.access).requireAccess(any(), any());
        var denied = assertThrows(BusinessException.class,
                () -> outsider.service.apply("1", RepairService.Action.START, new RepairController.Command(0L, "other")));
        assertEquals(403, denied.getStatus().value());
        verify(outsider.mapper, never()).lock(anyLong());
        verify(outsider.mapper, never()).transition(any());
    }

    private static final LocalDateTime PAST = LocalDateTime.now().minusDays(1);

    private record Fakes(RepairService service, RepairMapper mapper, ResourceAccessService access) {}

    private static Fakes fakes(RepairMapper.Row row, long userId, Role role) {
        var mapper = mock(RepairMapper.class);
        var current = mock(CurrentUser.class);
        var access = mock(ResourceAccessService.class);
        var students = mock(StudentLockService.class);
        var rooms = mock(RoomLocks.class);
        var residence = mock(ActiveResidence.class);
        when(current.require()).thenReturn(new CurrentUserSnapshot(userId, role, UserStatus.ACTIVE));
        when(mapper.detail(1L)).thenReturn(row);
        when(mapper.lock(1L)).thenReturn(row);
        when(rooms.lock(anyCollection())).thenReturn(Map.of(1L, new RoomLocks.Room(1L, 1L, 2L, 4, 1, true, true)));
        return new Fakes(new RepairService(mapper, current, access, students, rooms, residence), mapper, access);
    }

    private static RepairMapper.Row row(RepairMapper.Status status, long version, Long handler, LocalDateTime processed) {
        return new RepairMapper.Row(1L, 4L, 1L, 2L, "WATER", "leak", "desc", null, status, handler, PAST, processed,
                null, version, "student", "building", "101", handler == null ? null : "manager");
    }
}

package com.dormitory.modules.building;

import com.dormitory.common.page.PageRequest;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.room.RoomService;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.scope.ResourceAccessService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BuildingCourseTest {
    @Test void rejectsInvalidFilterBeforeQuerying() {
        var mapper = mock(BuildingMapper.class);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class),
                mock(CurrentUser.class), mock(RoomService.class));
        var page = new PageRequest(1L, 10, null, null);
        var error = assertThrows(BusinessException.class, () -> service.list(page, " "));
        assertEquals(400, error.getStatus().value());
        verifyNoInteractions(mapper);
    }

    @Test void usableEmptyRoomBlocksBothRetirementRoutes() {
        var mapper = mock(BuildingMapper.class);
        var current = mock(CurrentUser.class);
        var admin = mock(com.dormitory.security.CurrentUserSnapshot.class);
        when(admin.role()).thenReturn(com.dormitory.identity.Role.ADMIN);
        when(current.require()).thenReturn(admin);
        when(mapper.lock(1L)).thenReturn(new BuildingMapper.Row(1L, "A", "A", "east", 2L, "ACTIVE", null, null, "manager"));
        when(mapper.hasUsableRooms(1L)).thenReturn(true);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        assertEquals(409, assertThrows(BusinessException.class, () -> service.disable("1")).getStatus().value());
        assertEquals(409, assertThrows(BusinessException.class, () -> service.delete("1")).getStatus().value());
        verify(mapper, never()).disable(anyLong(), any());
    }
}

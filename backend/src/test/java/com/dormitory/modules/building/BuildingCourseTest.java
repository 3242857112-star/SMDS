package com.dormitory.modules.building;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.common.page.PageRequest;
import com.dormitory.exception.BusinessException;
import com.dormitory.exception.GlobalExceptionHandler;
import com.dormitory.identity.Role;
import com.dormitory.modules.room.RoomInput;
import com.dormitory.modules.room.RoomService;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.CurrentUserSnapshot;
import com.dormitory.security.scope.ResourceAccessService;
import com.dormitory.security.scope.ScopeFilter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BuildingCourseTest {
    private static CurrentUser admin() {
        var current = mock(CurrentUser.class);
        var snapshot = mock(CurrentUserSnapshot.class);
        when(snapshot.role()).thenReturn(Role.ADMIN);
        when(current.require()).thenReturn(snapshot);
        return current;
    }

    private static BuildingMapper.Row activeRow(long id) {
        return new BuildingMapper.Row(id, "A", "A", "east", 2L, "ACTIVE", null, null, "manager");
    }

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
        var current = admin();
        when(mapper.lock(1L)).thenReturn(activeRow(1L));
        when(mapper.hasUsableRooms(1L)).thenReturn(true);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        assertEquals(409, assertThrows(BusinessException.class, () -> service.disable("1")).getStatus().value());
        assertEquals(409, assertThrows(BusinessException.class, () -> service.delete("1")).getStatus().value());
        verify(mapper, never()).disable(anyLong(), any());
    }

    // 任务1：编号空白与重复输入回归。
    @Test void blankCodeOnCreateIsRejectedBeforeService() throws Exception {
        var service = mock(BuildingService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new BuildingController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/buildings").contentType("application/json")
                .content("{\"building\":{\"code\":\"   \",\"name\":\"楼栋\",\"address\":\"东区\",\"managerId\":\"2\"},\"rooms\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void duplicateCodeOnCreateIsRejected() {
        var mapper = mock(BuildingMapper.class);
        var current = admin();
        when(mapper.lockManager(2L)).thenReturn("ACTIVE");
        when(mapper.countByCode("B1", null)).thenReturn(1);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        var request = new BuildingController.Create(new BuildingController.Request("B1", "楼栋", "东区", "2"), List.of());
        var error = assertThrows(BusinessException.class, () -> service.create(request));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("楼栋编号已存在", error.getMessage());
        verify(mapper, never()).insert(any());
    }

    @Test void duplicateCodeOnUpdateIsRejectedButKeepsOwnCode() {
        var mapper = mock(BuildingMapper.class);
        var current = admin();
        when(mapper.lockManager(2L)).thenReturn("ACTIVE");
        when(mapper.countByCode("B1", 1L)).thenReturn(1);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        var error = assertThrows(BusinessException.class, () ->
                service.update("1", new BuildingController.Request("B1", "楼栋", "东区", "2")));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(mapper, never()).update(any());
        verify(mapper).countByCode("B1", 1L);
    }

    // 任务2：批量房号重复回滚断言。模拟 uk_room_number 冲突导致初始化失败时楼栋插入一并回滚。
    @Test void duplicateRoomBatchRollsBackBuildingInsert() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:buildingrollback;DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE building_probe(code VARCHAR(32))");
        try {
            var mapper = mock(BuildingMapper.class);
            var rooms = mock(RoomService.class);
            var current = admin();
            when(mapper.lockManager(2L)).thenReturn("ACTIVE");
            when(mapper.countByCode("B1", null)).thenReturn(0);
            when(mapper.insert(any(BuildingWrite.class))).thenAnswer(call -> {
                ((BuildingWrite) call.getArgument(0)).id = 1L;
                jdbc.update("INSERT INTO building_probe VALUES ('B1')");
                return 1;
            });
            doAnswer(call -> {
                jdbc.update("INSERT INTO building_probe VALUES ('101')");
                throw new DuplicateKeyException("uk_room_number");
            }).when(rooms).initialize(eq(1L), anyList());
            var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, rooms);
            var request = new BuildingController.Create(
                    new BuildingController.Request("B1", "楼栋", "东区", "2"),
                    List.of(new RoomInput("101", 1, "STANDARD", 4), new RoomInput("101", 1, "STANDARD", 4)));
            var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
            assertThrows(DuplicateKeyException.class, () ->
                    tx.executeWithoutResult(s -> service.create(request)));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM building_probe", Integer.class));
        } finally {
            jdbc.execute("SHUTDOWN");
        }
    }

    // 任务3：宿管 JOIN 与筛选总数一致性。断言编号被去空白、总数沿用计数 SQL（含 JOIN 与范围谓词）。
    @Test void listStripsCodeKeepsCountSqlAndPreservesFilteredTotal() {
        var mapper = mock(BuildingMapper.class);
        var access = mock(ResourceAccessService.class);
        var scope = new ScopeFilter(true, null, null);
        when(access.filter()).thenReturn(scope);
        var service = new BuildingService(mapper, access, mock(CurrentUser.class), mock(RoomService.class));
        var page = mock(IPage.class);
        var now = LocalDateTime.now();
        when(page.getRecords()).thenReturn(List.of(
                new BuildingMapper.Row(1L, "B1", "楼栋", "东区", 2L, "ACTIVE", now, now, "宿管")));
        when(page.getTotal()).thenReturn(25L);
        when(page.getCurrent()).thenReturn(1L);
        when(page.getSize()).thenReturn(10L);
        when(mapper.list(any(), eq(scope), eq("B1"))).thenReturn(page);
        var result = service.list(new PageRequest(1L, 10, null, null), "  B1  ");
        assertEquals(25L, result.total());
        assertEquals(1, result.records().size());
        assertEquals("B1", result.records().get(0).code());
        var captor = ArgumentCaptor.forClass(Page.class);
        verify(mapper).list(captor.capture(), eq(scope), eq("B1"));
        assertFalse(captor.getValue().optimizeCountSql());
    }

    // 任务5：依赖房间未停用/仍有效住宿时拒绝，及可停用样本。
    @Test void occupiedAccommodationBlocksBothRetirementRoutes() {
        var mapper = mock(BuildingMapper.class);
        var current = admin();
        when(mapper.lock(1L)).thenReturn(activeRow(1L));
        when(mapper.hasUsableRooms(1L)).thenReturn(false);
        when(mapper.hasOccupiedRooms(1L)).thenReturn(true);
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        assertEquals(409, assertThrows(BusinessException.class, () -> service.disable("1")).getStatus().value());
        assertEquals(409, assertThrows(BusinessException.class, () -> service.delete("1")).getStatus().value());
        verify(mapper, never()).disable(anyLong(), any());
    }

    @Test void disablableBuildingIsDisabled() {
        var mapper = mock(BuildingMapper.class);
        var current = admin();
        when(mapper.lock(1L)).thenReturn(activeRow(1L));
        when(mapper.hasUsableRooms(1L)).thenReturn(false);
        when(mapper.hasOccupiedRooms(1L)).thenReturn(false);
        when(mapper.disable(eq(1L), any())).thenReturn(1);
        when(mapper.detail(1L)).thenReturn(new BuildingMapper.Row(1L, "A", "A", "east", 2L, "DISABLED", null, null, "manager"));
        var service = new BuildingService(mapper, mock(ResourceAccessService.class), current, mock(RoomService.class));
        var view = service.disable("1");
        assertEquals("1", view.id());
        assertEquals("DISABLED", view.status());
        verify(mapper).disable(eq(1L), any());
    }
}

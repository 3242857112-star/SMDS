package com.dormitory.modules.building;

import java.time.LocalDateTime;
import java.util.List;
import com.dormitory.modules.room.RoomService;
import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.page.PageResult;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.Role;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.scope.ResourceAccessService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("db | prod")
class BuildingService {
    record View(String id, String code, String name, String address, String managerId, String status,
                LocalDateTime createdAt, LocalDateTime updatedAt, String managerName) {}

    private final BuildingMapper mapper;
    private final ResourceAccessService access;
    private final CurrentUser currentUser;
    private final RoomService rooms;

    BuildingService(BuildingMapper mapper, ResourceAccessService access, CurrentUser currentUser, RoomService rooms) {
        this.mapper = mapper;
        this.access = access;
        this.currentUser = currentUser;
        this.rooms = rooms;
    }

    @Transactional(readOnly = true)
    public PageResult<View> list(PageRequest request, String code) {
        if (code != null && (code.isBlank() || code.length() > 32)) {
            throw new BusinessException(BAD_REQUEST, "楼栋编号无效");
        }
        var page = mapper.list(request.toMyBatisPage(), access.filter(), code == null ? null : code.strip());
        return new PageResult<>(page.getRecords().stream().map(BuildingService::view).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional(readOnly = true)
    public View detail(String textId) {
        long id = ApiIds.parse(textId);
        var scope = access.filter();
        var row = required(mapper.detail(id));
        Long student = scope.studentId();
        if (!scope.includes(student != null && mapper.studentLivesHere(id, student) ? student : null,
                row.managerId())) throw new BusinessException(FORBIDDEN, "无权查看此楼栋");
        return view(row);
    }

    @Transactional
    public View create(BuildingController.Create request) {
        requireAdmin();
        var row = prepare(null, request.building());
        if (mapper.insert(row) != 1 || row.id == null) throw new IllegalStateException("Building insert failed");
        rooms.initialize(row.id, request.rooms() == null ? List.of() : request.rooms());
        return view(required(mapper.detail(row.id)));
    }

    @Transactional
    public View update(String textId, BuildingController.Request request) {
        requireAdmin();
        long id = ApiIds.parse(textId);
        var row = prepare(id, request);
        if (!"ACTIVE".equals(required(mapper.lock(id)).status())) {
            throw new BusinessException(CONFLICT, "楼栋已停用");
        }
        WriteChecks.exactlyOne(mapper.update(row));
        return view(required(mapper.detail(id)));
    }

    @Transactional
    public View disable(String textId) {
        requireAdmin();
        long id = ApiIds.parse(textId);
        var row = required(mapper.lock(id));
        if (!"ACTIVE".equals(row.status()) || mapper.hasUsableRooms(id) || mapper.hasOccupiedRooms(id)) {
            throw new BusinessException(CONFLICT, "楼栋已停用、仍有未停用房间或有效住宿");
        }
        WriteChecks.exactlyOne(mapper.disable(id, BusinessTime.now()));
        return view(required(mapper.detail(id)));
    }

    @Transactional
    public void delete(String textId) {
        requireAdmin();
        long id = ApiIds.parse(textId);
        var building = required(mapper.lock(id));
        if (!"ACTIVE".equals(building.status())) return;
        if (mapper.hasUsableRooms(id) || mapper.hasOccupiedRooms(id)) {
            throw new BusinessException(CONFLICT, "楼栋仍有未停用房间或有效住宿");
        }
        WriteChecks.exactlyOne(mapper.disable(id, BusinessTime.now()));
    }

    private BuildingWrite prepare(Long id, BuildingController.Request request) {
        long managerId = ApiIds.parse(request.managerId());
        if (!"ACTIVE".equals(mapper.lockManager(managerId))) {
            throw new BusinessException(CONFLICT, "请选择已启用的宿管员");
        }
        if (mapper.countByCode(request.code().trim(), id) != 0) {
            throw new BusinessException(CONFLICT, "楼栋编号已存在");
        }
        return new BuildingWrite(id, request, managerId, BusinessTime.now());
    }

    private void requireAdmin() {
        if (currentUser.require().role() != Role.ADMIN) throw new BusinessException(FORBIDDEN, "仅管理员可维护楼栋");
    }

    private static BuildingMapper.Row required(BuildingMapper.Row row) {
        if (row == null) throw new BusinessException(NOT_FOUND, "楼栋不存在");
        return row;
    }

    private static View view(BuildingMapper.Row row) {
        return new View(ApiIds.format(row.id()), row.code(), row.name(), row.address(),
                ApiIds.format(row.managerId()), row.status(), row.createdAt(), row.updatedAt(), row.managerName());
    }
}

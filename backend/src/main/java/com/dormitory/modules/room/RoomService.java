package com.dormitory.modules.room;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.List;
import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.page.PageResult;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.visitor.VisitorLifecycleService;
import com.dormitory.security.scope.ResourceAccessService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("db | prod")
public class RoomService {
    record View(String id, String buildingId, String buildingName, String roomNo, int floorNo, String roomType,
                int capacity, int occupiedCount, String status, LocalDateTime createdAt, LocalDateTime updatedAt) {}

    private final RoomMapper mapper;
    private final RoomLocks locks;
    private final ResourceAccessService access;
    private final VisitorLifecycleService visitors;

    RoomService(RoomMapper mapper, RoomLocks locks, ResourceAccessService access, VisitorLifecycleService visitors) {
        this.mapper = mapper;
        this.locks = locks;
        this.access = access;
        this.visitors = visitors;
    }

    @Transactional(readOnly = true)
    public PageResult<View> list(PageRequest request, String buildingId) {
        var page = mapper.list(request.toMyBatisPage(), access.filter(),
                buildingId == null ? null : ApiIds.parse(buildingId));
        return new PageResult<>(page.getRecords().stream().map(RoomService::view).toList(), page.getTotal(),
                page.getCurrent(), page.getSize());
    }

    @Transactional(readOnly = true)
    public View detail(String textId) {
        long id = ApiIds.parse(textId);
        var scope = access.filter();
        var row = required(mapper.detail(id));
        Long student = scope.studentId();
        if (!scope.includes(student != null && mapper.studentLivesHere(id, student) ? student : null,
                row.managerId())) throw new BusinessException(FORBIDDEN, "无权查看此房间");
        return view(row);
    }

    @Transactional
    public View create(RoomController.Create request) {
        long buildingId = ApiIds.parse(request.buildingId());
        requireWritableBuilding(buildingId);
        return view(required(mapper.detail(insert(buildingId, request.room()))));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void initialize(long buildingId, List<RoomInput> rooms) {
        if (rooms.isEmpty()) return;
        requireWritableBuilding(buildingId);
        for (var input : rooms) insert(buildingId, input);
    }

    private void requireWritableBuilding(long buildingId) {
        var building = mapper.lockBuilding(buildingId);
        if (building == null) throw new BusinessException(NOT_FOUND, "楼栋不存在");
        authorize(building.managerId());
        if (!"ACTIVE".equals(building.status())) throw conflict("楼栋已停用");
    }

    private long insert(long buildingId, RoomInput input) {
        var draft = new RoomMapper.Draft(null, buildingId, input, BusinessTime.now());
        if (mapper.insert(draft) != 1 || draft.id == null) throw new IllegalStateException("Room insert failed");
        return draft.id;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View update(String textId, RoomInput input) {
        long id = ApiIds.parse(textId);
        var room = locks.lock(Set.of(id)).get(id);
        authorize(room.managerId());
        if (!room.buildingActive()) throw conflict("楼栋已停用");
        if (input.capacity() < room.occupied() || input.capacity() < mapper.largestActiveBed(id)) {
            throw conflict("新容量无法容纳现有住宿床位");
        }
        WriteChecks.exactlyOne(mapper.update(new RoomMapper.Draft(id, room.buildingId(), input, BusinessTime.now())));
        return view(required(mapper.detail(id)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View changeStatus(String textId, String status) {
        long id = ApiIds.parse(textId);
        var room = locks.lock(Set.of(id)).get(id);
        authorize(room.managerId());
        if (!room.buildingActive()) throw conflict("楼栋已停用");
        var current = required(mapper.detail(id));
        if (status.equals(current.status())) return view(current);
        if (!"DISABLED".equals(status)) locks.requireNoActiveRepair(id);
        if ("DISABLED".equals(status)) {
            if (room.occupied() != 0 || mapper.largestActiveBed(id) != 0) throw conflict("房间仍有有效住宿");
            visitors.cancelRegisteredForRoom(id, "房间停用");
        }
        WriteChecks.exactlyOne(mapper.status(id, status, BusinessTime.now()));
        return view(required(mapper.detail(id)));
    }

    private void authorize(long managerId) { access.requireAccess(null, managerId); }

    private static RoomMapper.Row required(RoomMapper.Row row) {
        if (row == null) throw new BusinessException(NOT_FOUND, "房间不存在");
        return row;
    }

    private static BusinessException conflict(String message) { return new BusinessException(CONFLICT, message); }

    private static View view(RoomMapper.Row row) {
        return new View(ApiIds.format(row.id()), ApiIds.format(row.buildingId()), row.buildingName(),
                row.roomNo(), row.floorNo(), row.roomType(), row.capacity(), row.occupiedCount(), row.status(),
                row.createdAt(), row.updatedAt());
    }
}

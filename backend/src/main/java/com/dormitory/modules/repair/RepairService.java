package com.dormitory.modules.repair;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.page.PageResult;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.Role;
import com.dormitory.identity.StudentLockService;
import com.dormitory.modules.room.RoomLocks;
import com.dormitory.modules.accommodation.ActiveResidence;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.scope.ResourceAccessService;
import com.dormitory.modules.repair.RepairMapper.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.dormitory.modules.repair.RepairMapper.Status.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
@Profile("db | prod")
class RepairService {
    enum Action {
        START(SUBMITTED, PROCESSING), RESOLVE(PROCESSING, PENDING_CONFIRM),
        CONFIRM(PENDING_CONFIRM, COMPLETED), REJECT(PENDING_CONFIRM, REOPENED), CANCEL(SUBMITTED, CANCELLED);

        final Status from;
        final Status to;

        Action(Status from, Status to) { this.from = from; this.to = to; }
    }

    record View(String id, String studentId, String roomId, String category, String title, String description,
                List<String> imageUrls, Status status, String handlerId, LocalDateTime submittedAt,
                LocalDateTime processedAt, LocalDateTime completedAt, long version,
                String studentName, String buildingName, String roomNo, String handlerName) {}
    record LogView(String id, String operatorId, String action, String note, Status beforeStatus, Status afterStatus,
                   LocalDateTime operatedAt) {}
    record Detail(View repair, List<LogView> logs) {}

    private final RepairMapper mapper;
    private final CurrentUser current;
    private final ResourceAccessService access;
    private final StudentLockService students;
    private final RoomLocks rooms;
    private final ActiveResidence residence;

    RepairService(RepairMapper mapper, CurrentUser current, ResourceAccessService access,
                  StudentLockService students, RoomLocks rooms, ActiveResidence residence) {
        this.mapper = mapper;
        this.current = current;
        this.access = access;
        this.students = students;
        this.rooms = rooms;
        this.residence = residence;
    }

    @Transactional(readOnly = true)
    public PageResult<View> list(PageRequest request, Status status) {
        var page = mapper.list(request.toMyBatisPage(), access.filter(), status);
        return new PageResult<>(page.getRecords().stream().map(RepairService::view).toList(), page.getTotal(),
                page.getCurrent(), page.getSize());
    }

    @Transactional(readOnly = true)
    public Detail detail(String textId) {
        long id = ApiIds.parse(textId);
        var row = required(mapper.detail(id));
        access.requireAccess(row.studentId(), row.managerId());
        return new Detail(view(row), mapper.logs(id).stream().map(log -> new LogView(ApiIds.format(log.id()),
                ApiIds.format(log.operatorId()), log.action(), log.note(), log.beforeStatus(),
                log.afterStatus(), log.operatedAt())).toList());
    }

    @Transactional
    public View create(RepairController.Create input) {
        var user = current.require();
        if (user.role() != Role.STUDENT) throw forbidden();
        students.lockActiveStudents(Set.of(user.id()));
        Long room = residence.locate(user.id());
        if (room == null) throw conflict("没有有效住宿");
        rooms.lock(Set.of(room));
        if (!residence.matchesLockedRoom(user.id(), room)) throw conflict("住宿已变化");
        var now = BusinessTime.now();
        var draft = new Draft(user.id(), room, input, now);
        if (mapper.insert(draft) != 1 || draft.id == null) throw new IllegalStateException("Repair insert failed");
        WriteChecks.exactlyOne(mapper.append(new Event(draft.id, user.id(), "SUBMIT", "提交报修", null, SUBMITTED, now)));
        return view(required(mapper.detail(draft.id)));
    }

    @Transactional
    public View update(String textId, RepairController.Update input) {
        long id = ApiIds.parse(textId);
        var user = current.require();
        var initial = required(mapper.detail(id));
        if (user.role() != Role.STUDENT || user.id() != initial.studentId()) throw forbidden();

        // Use the same lock order as the state machine so an edit cannot race with START.
        rooms.lock(Set.of(initial.roomId()));
        var row = required(mapper.lock(id));
        if (row.status() != SUBMITTED || row.version() != input.version() || row.version() == 4294967295L) {
            throw conflict("报修状态或版本已变化，请刷新后重试");
        }
        WriteChecks.exactlyOne(mapper.updateDetails(id, row.version(), input.details(), BusinessTime.now()));
        return view(required(mapper.detail(id)));
    }

    @Transactional
    public View apply(String textId, Action action, RepairController.Command input) {
        long id = ApiIds.parse(textId);
        var user = current.require();
        var initial = required(mapper.detail(id));
        access.requireAccess(initial.studentId(), initial.managerId());
        var room = rooms.lock(Set.of(initial.roomId())).get(initial.roomId());
        var row = required(mapper.lock(id));
        access.requireAccess(row.studentId(), room.managerId());
        boolean owner = user.role() == Role.STUDENT && user.id() == row.studentId();
        boolean allowed = switch (action) {
            case CONFIRM, REJECT -> owner;
            case START -> user.role() != Role.STUDENT;
            case RESOLVE -> user.role() == Role.ADMIN || Objects.equals(user.id(), row.handlerId());
            case CANCEL -> owner || user.role() != Role.STUDENT;
        };
        if (!allowed) throw forbidden();
        boolean restarting = action == Action.START && row.status() == REOPENED;
        if (row.status() != action.from && !restarting) throw conflict("报修状态已变化，请刷新后重试");
        if (row.version() == 4294967295L) throw conflict("报修记录版本已到上限，请重新提交报修");
        if (row.version() != input.version()) throw conflict("报修记录已被其他人更新，请刷新后重试");
        var now = BusinessTime.now();
        if (now.isBefore(row.submittedAt()) || row.processedAt() != null && now.isBefore(row.processedAt())) {
            throw conflict("当前时间早于报修记录时间");
        }
        Long handler = action == Action.START ? Long.valueOf(user.id()) : row.handlerId();
        var processed = action == Action.START ? now : row.processedAt();
        var completed = action == Action.CONFIRM ? now : null;
        WriteChecks.exactlyOne(mapper.transition(new Change(id, row.version(), row.status(), action.to,
                handler, processed, completed, now)));
        WriteChecks.exactlyOne(mapper.append(new Event(id, user.id(), action.name(), input.note().trim(),
                row.status(), action.to, now)));
        if (action == Action.START) rooms.beginRepairCycle(row.roomId(), id, row.version() + 1, now);
        if (action == Action.RESOLVE) rooms.finishRepairCycle(row.roomId(), id, now);
        return view(required(mapper.detail(id)));
    }

    private static Row required(Row row) {
        if (row == null) throw new BusinessException(NOT_FOUND, "报修记录不存在");
        return row;
    }

    private static BusinessException conflict(String message) { return new BusinessException(CONFLICT, message); }
    private static BusinessException forbidden() { return new BusinessException(FORBIDDEN, "无权执行此报修操作"); }

    private static View view(Row row) {
        return new View(ApiIds.format(row.id()), ApiIds.format(row.studentId()), ApiIds.format(row.roomId()),
                row.category(), row.title(), row.description(), row.imageUrls(), row.status(),
                row.handlerId() == null ? null : ApiIds.format(row.handlerId()), row.submittedAt(),
                row.processedAt(), row.completedAt(), row.version(), row.studentName(), row.buildingName(),
                row.roomNo(), row.handlerName());
    }
}

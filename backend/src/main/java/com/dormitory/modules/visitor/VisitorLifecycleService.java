package com.dormitory.modules.visitor;

import java.time.LocalDateTime;
import java.util.List;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.visitor.VisitorPorts.Scope;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Owner-owned commands for room and accommodation orchestration, with no HTTP routes. */
public class VisitorLifecycleService {
    private final VisitorPorts ports;
    private final VisitorMapper mapper;

    public VisitorLifecycleService(VisitorPorts ports, VisitorMapper mapper) {
        this.ports = ports;
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean hasInsideForStudentInRoom(long studentId, long roomId) {
        requireManagedRoom(roomId);
        return mapper.lockInside(roomId,studentId) != null;
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public boolean hasInsideForRoom(long roomId) {
        requireManagedRoom(roomId);
        return mapper.lockInside(roomId,null) != null;
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public int cancelRegisteredForRoom(long roomId, String reason) {
        long operator = requireManagedRoom(roomId);
        if (reason == null || reason.isBlank() || reason.codePoints().anyMatch(Character::isISOControl)
                || reason.trim().codePointCount(0,reason.trim().length()) > 255) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,"取消原因无效");
        }
        var rows = mapper.lockRoomLifecycleRows(roomId);
        if (rows.stream().anyMatch(row -> row.status() == VisitorMapper.Status.INSIDE)) {
            throw new BusinessException(HttpStatus.CONFLICT,"房间仍有访客在内");
        }
        return cancelRows(rows, operator, reason.trim());
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public int cancelRegisteredForStay(long accommodationId, long studentId, long roomId, LocalDateTime checkInAt, String reason) {
        long operator = requireManagedRoom(roomId);
        var rows = mapper.lockRegisteredForStay(studentId, roomId, checkInAt);
        if (!rows.isEmpty() && mapper.hasAmbiguousStayBoundary(accommodationId, studentId, roomId, checkInAt)) {
            throw new BusinessException(HttpStatus.CONFLICT, "待访预约与住宿时间边界重叠");
        }
        return cancelRows(rows, operator, reason);
    }

    private int cancelRows(List<VisitorMapper.Key> rows, long operator, String reason) {
        var now = ports.now();
        for (var row : rows) {
            if (row.version() == 4294967295L || mapper.transition(row,VisitorMapper.Status.CANCELLED,
                    now,operator,reason) != 1) {
                throw new BusinessException(HttpStatus.CONFLICT,"访问单状态或版本已变化");
            }
        }
        return rows.size();
    }

    private long requireManagedRoom(long id) {
        var actor = ports.requireActor();
        var room = ports.requireLockedRoom(id);
        if (actor.scope() == Scope.SELF || (actor.scope() == Scope.MANAGED_BUILDINGS && actor.id() != room.managerId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN,"无权操作此房间的访问单");
        }
        return actor.id();
    }
}

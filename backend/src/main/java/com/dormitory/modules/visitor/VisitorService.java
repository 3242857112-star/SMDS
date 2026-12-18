package com.dormitory.modules.visitor;

import java.time.LocalDateTime;
import java.util.List;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.visitor.VisitorApi.*;
import com.dormitory.modules.visitor.VisitorMapper.*;
import com.dormitory.modules.visitor.VisitorPorts.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.http.HttpStatus.*;

/** The common composition layer supplies trusted ports and exposes this bean through its transaction proxy. */
public class VisitorService {
    private final VisitorPorts ports;
    private final VisitorMapper mapper;

    public VisitorService(VisitorPorts ports, VisitorMapper mapper) {
        this.ports = ports;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VisitorPageVO list(Query query) {
        Actor actor = ports.requireActor();
        Page page = ports.page(query.pageNum(), query.pageSize(), query.sort(), query.direction());
        var from = time(query.expectedFrom());
        var to = time(query.expectedTo());
        if (from != null && to != null && from.isAfter(to)) throw error(BAD_REQUEST, "预计时间区间无效");
        String name = query.visitorName() == null ? null : text(query.visitorName(), 50, true);
        Status status;
        try {
            status = query.status() == null ? null : Status.valueOf(query.status());
        } catch (IllegalArgumentException invalid) {
            throw error(BAD_REQUEST, "访客状态无效");
        }
        var filter = new Filter(actor.scope() == Scope.SELF ? actor.id() : null,
                actor.scope() == Scope.MANAGED_BUILDINGS ? actor.id() : null, status,
                id(query.studentId()), id(query.roomId()), id(query.buildingId()), from, to,
                name == null ? null : "%" + escapeLike(name) + "%");
        long total = mapper.count(filter);
        var records = page.offsetValue() >= total ? List.<VisitorVO>of() : mapper.list(filter,page).stream().map(this::view).toList();
        return new VisitorPageVO(records,total,page.pageNum(),page.pageSize());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VisitorDetailVO detail(long id) {
        Actor actor = ports.requireActor();
        Row row = required(mapper.detail(id));
        authorize(actor,row.studentId(),row.managerId());
        return new VisitorDetailVO(view(row), mapper.logs(id).stream().map(this::log).toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public VisitorVO register(Create input) {
        Actor actor = ports.requireActor();
        Long requested = id(input.studentId());
        final long student;
        if (actor.scope() == Scope.SELF) {
            if (requested != null && requested != actor.id()) throw forbidden();
            student = actor.id();
        } else {
            if (requested == null) throw error(BAD_REQUEST,"请选择被访学生");
            student = requested;
        }
        String name = text(input.visitorName(),50,true);
        String phone = text(input.phone(),20,false);
        String purpose = text(input.purpose(),255,true);
        LocalDateTime expected = time(input.expectedAt());
        if (expected == null) throw error(BAD_REQUEST,"请填写预计到访时间");

        boolean activeStudent = ports.lockStudent(student);
        Long accommodationId = id(input.accommodationId());
        if (accommodationId == null) throw error(BAD_REQUEST,"请选择有效住宿");
        Long roomId = ports.locateStay(accommodationId,student);
        if (roomId == null) throw conflict("学生没有有效住宿");
        Room room = ports.lockRoom(roomId);
        authorize(actor,student,room.managerId());
        if (!activeStudent) throw conflict("学生状态不允许登记");
        requireAvailable(student,room,accommodationId);
        LocalDateTime now = ports.now();
        if (expected.isBefore(now)) throw error(BAD_REQUEST,"预计到访时间不能早于当前时间");
        var duplicate = new Duplicate(accommodationId,student,roomId,name,phone,expected);
        if (mapper.lockDuplicate(duplicate) != null) throw conflict("相同访问已登记");
        var draft = new Draft(duplicate,purpose,actor.id(),now);
        if (mapper.insert(draft) != 1 || draft.getId() == null) throw new IllegalStateException("Visitor insert failed");
        return view(required(mapper.detail(draft.getId())));
    }

    @Transactional(rollbackFor = Exception.class)
    public VisitorVO update(long id, Update input) {
        Actor actor = ports.requireActor();
        Key located = required(mapper.locate(id));
        boolean activeStudent = ports.lockStudent(located.studentId());
        Room room = ports.lockRoom(located.roomId());
        authorize(actor, located.studentId(), room.managerId());
        if (!activeStudent || located.accommodationId() == null) throw conflict("访问单没有可修改的有效住宿");
        requireAvailable(located.studentId(), room, located.accommodationId());

        Key locked = required(mapper.lock(id));
        if (!locked.equals(located) || locked.status() != Status.REGISTERED
                || locked.version() != input.version() || locked.version() == 4294967295L) {
            throw conflict("访问单状态或版本已变化");
        }
        String name = text(input.visitorName(), 50, true);
        String phone = input.keepPhone() ? required(mapper.detail(id)).phone() : text(input.phone(), 20, false);
        String purpose = text(input.purpose(), 255, true);
        LocalDateTime now = ports.now();
        LocalDateTime expected = ports.parseTime(input.expectedAt());
        if (expected.isBefore(now)) throw error(BAD_REQUEST, "预计到访时间不能早于当前时间");
        var visit = new Duplicate(locked.accommodationId(), locked.studentId(), locked.roomId(), name, phone, expected, id);
        if (mapper.lockDuplicate(visit) != null) throw conflict("相同访问已登记");
        if (mapper.updateDetails(locked, visit, purpose, now) != 1) throw conflict("访问单已变化");
        return view(required(mapper.detail(id)));
    }

    @Transactional(rollbackFor = Exception.class)
    public VisitorVO enter(long id, Action input) {
        return transition(id,input.version(),text(input.remark(),255,false), Status.INSIDE);
    }

    @Transactional(rollbackFor = Exception.class)
    public VisitorVO leave(long id, Action input) {
        return transition(id,input.version(),text(input.remark(),255,false), Status.LEFT);
    }

    @Transactional(rollbackFor = Exception.class)
    public VisitorVO cancel(long id, Cancel input) {
        return transition(id,input.version(),text(input.cancelReason(),255,true), Status.CANCELLED);
    }

    private VisitorVO transition(long id, Long version, String note, Status next) {
        Actor actor = ports.requireActor();
        if (actor.scope() == Scope.SELF && next != Status.CANCELLED) throw forbidden();
        if (version == null || version < 0 || version > 4294967295L) throw error(BAD_REQUEST,"版本无效");
        Key located = required(mapper.locate(id));
        boolean activeStudent = ports.lockStudent(located.studentId());
        Room room = ports.lockRoom(located.roomId());
        authorize(actor,located.studentId(),room.managerId());
        if (next == Status.INSIDE) {
            if (!activeStudent) throw conflict("学生状态不允许入场");
            requireAvailable(located.studentId(),room,located.accommodationId());
        }
        Key locked = required(mapper.lock(id));
        if (locked.studentId() != located.studentId() || locked.roomId() != located.roomId()) throw conflict("访问单已变化");
        Status expected = next == Status.LEFT ? Status.INSIDE : Status.REGISTERED;
        if (locked.status() != expected || locked.version() != version || locked.version() == 4294967295L) {
            throw conflict("访问单状态或版本已变化");
        }
        LocalDateTime now = ports.now();
        if (next == Status.LEFT && now.isBefore(locked.enteredAt())) throw conflict("离场时间不能早于进场时间");
        if (mapper.transition(locked,next,now,actor.id(),note) != 1) throw conflict("访问单已变化");
        if (next != Status.CANCELLED && mapper.appendLog(id,actor.id(),next == Status.INSIDE ? "ENTER" : "LEAVE",now,note) != 1) {
            throw new IllegalStateException("Visitor log insert failed");
        }
        return view(required(mapper.detail(id)));
    }

    private void requireAvailable(long student, Room room, Long accommodationId) {
        if (!room.buildingActive() || !room.available()) throw conflict("房间不可用或有效住宿已变化");
        boolean current = accommodationId == null
                ? ports.lockAndCheckActiveAccommodation(student,room.id())
                : ports.matchesLockedStay(accommodationId,student,room.id());
        if (!current) {
            throw conflict("房间不可用或有效住宿已变化");
        }
    }

    private static void authorize(Actor actor, long student, long manager) {
        if ((actor.scope() == Scope.SELF && actor.id() != student)
                || (actor.scope() == Scope.MANAGED_BUILDINGS && actor.id() != manager)) throw forbidden();
    }

    private VisitorVO view(Row row) {
        return new VisitorVO(str(row.id()),row.visitorName(),mask(row.phone()),str(row.studentId()),row.studentName(),
                str(row.roomId()),row.roomNo(),str(row.buildingId()),row.buildingName(),row.purpose(),
                format(row.expectedAt()),format(row.enteredAt()),format(row.leftAt()),row.status().name(),
                str(row.registeredBy()),row.registeredByName(),row.version(),format(row.createdAt()),format(row.updatedAt()),
                format(row.cancelledAt()),str(row.cancelledBy()),row.cancelledByName(),row.cancelReason(),str(row.accommodationId()));
    }

    private VisitorLogVO log(Log row) {
        return new VisitorLogVO(str(row.id()),str(row.visitorId()),str(row.operatorId()),row.operatorName(),row.action(),
                format(row.operatedAt()),row.remark(),format(row.createdAt()));
    }

    private static String mask(String phone) {
        if (phone == null) return null;
        int size = phone.codePointCount(0,phone.length());
        return size <= 4 ? "*".repeat(size) : "*".repeat(size - 4) + phone.substring(phone.offsetByCodePoints(0,size-4));
    }

    private LocalDateTime time(String value) { return value == null ? null : ports.parseTime(value); }
    private String format(LocalDateTime value) { return value == null ? null : ports.formatTime(value); }
    private Long id(String value) { return value == null ? null : ports.parseId(value); }
    private static String str(Long value) { return value == null ? null : value.toString(); }

    private static String escapeLike(String name) { return name.replace("!", "!!").replace("%", "!%").replace("_", "!_"); }

    private static String text(String raw, int max, boolean required) {
        if (raw != null && raw.codePoints().anyMatch(Character::isISOControl)) throw error(BAD_REQUEST,"文本含控制字符");
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            if (required) throw error(BAD_REQUEST,"缺少必填文本");
            return null;
        }
        if (value.codePointCount(0,value.length()) > max) throw error(BAD_REQUEST,"文本长度超限");
        return value;
    }

    private static <T> T required(T value) {
        if (value == null) throw error(NOT_FOUND,"访问单不存在");
        return value;
    }
    private static BusinessException forbidden() { return error(FORBIDDEN,"无权操作此访问单"); }
    private static BusinessException conflict(String message) { return error(CONFLICT,message); }
    private static BusinessException error(HttpStatus status,String message) { return new BusinessException(status,message); }
}

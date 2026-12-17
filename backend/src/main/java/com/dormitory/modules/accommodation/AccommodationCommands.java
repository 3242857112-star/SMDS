package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;
import com.dormitory.exception.BusinessException;

import java.time.LocalDateTime;
import com.dormitory.common.time.BusinessTime;
import java.util.Set;
import java.util.function.Supplier;

import static org.springframework.http.HttpStatus.*;

final class AccommodationCommands {
    private final AccommodationRepository repository;
    private final AccommodationDependencies dependencies;
    private final TransactionTemplate transaction;

    AccommodationCommands(AccommodationRepository repository, AccommodationDependencies dependencies,
                          TransactionTemplate transaction) {
        this.repository = repository;
        this.dependencies = dependencies;
        this.transaction = transaction;
    }

    Accommodation checkIn(AccommodationAccess.Actor actor, long student, long room, int bed, String reason) {
        return execute(actor, () -> {
            dependencies.lockStudent(student);
            var destination = dependencies.lockRooms(Set.of(room)).get(room);
            authorize(actor, destination);
            requireBed(destination, room, bed, true);
            if (repository.activeStudent(student)) throw conflict("该学生已有在住宿记录");
            var row = repository.insert(Accommodation.checkIn(student, room, bed, now(), actor.id()));
            dependencies.changeOccupiedCount(room, 1);
            repository.append(AccommodationLog.checkIn(row, reason));
            return row;
        });
    }

    Accommodation checkOut(AccommodationAccess.Actor actor, long id, String reason) {
        var source = active(actor, id);
        return execute(actor, () -> {
            dependencies.lockStudent(source.studentId());
            authorize(actor, dependencies.lockRooms(Set.of(source.roomId())).get(source.roomId()));
            dependencies.requireNoInsideVisitors(source.studentId(), source.roomId());
            var closed = source.checkOut(now(), actor.id());
            close(closed);
            dependencies.cancelPendingVisitors(source.id(), source.studentId(), source.roomId(), source.checkInAt(), "关联住宿已退宿");
            dependencies.changeOccupiedCount(source.roomId(), -1);
            repository.append(AccommodationLog.checkOut(closed, reason));
            return closed;
        });
    }

    Accommodation transfer(AccommodationAccess.Actor actor, long id, long room, int bed, String reason) {
        var source = active(actor, id);
        boolean movingRoom = source.roomId() != room;
        return execute(actor, () -> {
            dependencies.lockStudent(source.studentId());
            var rooms = dependencies.lockRooms(movingRoom ? Set.of(source.roomId(), room) : Set.of(room));
            authorize(actor, rooms.get(source.roomId()));
            var destination = rooms.get(room);
            authorize(actor, destination);
            if (!movingRoom && source.bedNo() == bed) throw conflict("目标床位与当前床位相同");
            requireBed(destination, room, bed, movingRoom);
            dependencies.requireNoInsideVisitors(source.studentId(), source.roomId());

            var at = now();
            var previous = source.transferOut(at, actor.id());
            close(previous);
            dependencies.cancelPendingVisitors(source.id(), source.studentId(), source.roomId(), source.checkInAt(), "原住宿已变更");
            var replacement = repository.insert(
                    Accommodation.checkIn(source.studentId(), room, bed, at, actor.id()));
            if (movingRoom) {
                dependencies.changeOccupiedCount(source.roomId(), -1);
                dependencies.changeOccupiedCount(room, 1);
            }
            repository.append(AccommodationLog.transfer(previous, replacement, reason));
            return replacement;
        });
    }

    private Accommodation active(AccommodationAccess.Actor actor, long id) {
        requireManager(actor);
        var row = repository.find(actor, id)
                .orElseThrow(() -> new BusinessException(NOT_FOUND, "住宿记录不存在"));
        if (row.status() != Accommodation.Status.ACTIVE) throw conflict("住宿记录已结束");
        return row;
    }

    private void close(Accommodation row) {
        if (!repository.close(row)) throw conflict("住宿记录已结束");
    }

    private void requireBed(AccommodationDependencies.Room room, long id, int bed, boolean needsCapacity) {
        if (!room.available() || bed < 1 || bed > room.capacity()) {
            throw conflict("房间不可用或床号超出容量");
        }
        if ((needsCapacity && room.occupiedCount() >= room.capacity()) || repository.occupied(id, bed)) {
            throw conflict("房间已满或床位已占用");
        }
    }

    private static void authorize(AccommodationAccess.Actor actor, AccommodationDependencies.Room room) {
        if (room == null) throw new BusinessException(NOT_FOUND, "房间不存在");
        if (actor.role() == AccommodationAccess.Role.DORM_MANAGER && actor.id() != room.managerId()) {
            throw new BusinessException(FORBIDDEN, "无权管理该楼栋");
        }
    }

    private static void requireManager(AccommodationAccess.Actor actor) {
        if (actor.role() == AccommodationAccess.Role.STUDENT) {
            throw new BusinessException(FORBIDDEN, "学生无权办理住宿操作");
        }
    }

    private Accommodation execute(AccommodationAccess.Actor actor, Supplier<Accommodation> action) {
        requireManager(actor);
        try {
            return transaction.execute(status -> action.get());
        } catch (DuplicateKeyException ex) {
            throw conflict("学生已有住宿记录或床位已占用");
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(BAD_REQUEST, ex.getMessage());
        }
    }

    private static BusinessException conflict(String message) {
        return new BusinessException(CONFLICT, message);
    }

    private static LocalDateTime now() {
        return BusinessTime.now();
    }
}

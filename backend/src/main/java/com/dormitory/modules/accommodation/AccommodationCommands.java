package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneId;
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
            dependencies.changeOccupiedCount(source.roomId(), -1);
            repository.append(AccommodationLog.checkOut(closed, reason));
            return closed;
        });
    }

    private Accommodation active(AccommodationAccess.Actor actor, long id) {
        requireManager(actor);
        var row = repository.find(actor, id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "住宿记录不存在"));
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
        if (room == null) throw new ResponseStatusException(NOT_FOUND, "房间不存在");
        if (actor.role() == AccommodationAccess.Role.DORM_MANAGER && actor.id() != room.managerId()) {
            throw new ResponseStatusException(FORBIDDEN, "无权管理该楼栋");
        }
    }

    private static void requireManager(AccommodationAccess.Actor actor) {
        if (actor.role() == AccommodationAccess.Role.STUDENT) {
            throw new ResponseStatusException(FORBIDDEN, "学生无权办理住宿操作");
        }
    }

    private Accommodation execute(AccommodationAccess.Actor actor, Supplier<Accommodation> action) {
        requireManager(actor);
        try {
            return transaction.execute(status -> action.get());
        } catch (DuplicateKeyException ex) {
            throw conflict("学生已有住宿记录或床位已占用");
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(BAD_REQUEST, ex.getMessage());
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(CONFLICT, message);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
    }
}

package com.dormitory.modules.accommodation;

import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.modules.room.RoomLocks;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Accommodation-owned lookup for commands that already hold the student lock. */
@Service
@Profile("db | prod")
public class ActiveResidence {
    private final AccommodationMapper mapper;
    private final RoomLocks rooms;

    ActiveResidence(AccommodationMapper mapper, RoomLocks rooms) {
        this.mapper = mapper;
        this.rooms = rooms;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Long locate(long studentId) {
        WriteChecks.requireWriteTransaction();
        return mapper.activeRoom(studentId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Long locateStay(long id, long studentId) {
        WriteChecks.requireWriteTransaction();
        return mapper.roomForActiveStay(id, studentId, false);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean matchesLockedStay(long id, long studentId, long roomId) {
        rooms.requireLocked(roomId);
        Long activeRoom = mapper.roomForActiveStay(id, studentId, true);
        return activeRoom != null && activeRoom == roomId;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean matchesLockedRoom(long studentId, long roomId) {
        rooms.requireLocked(roomId);
        Long active = mapper.lockActiveRoom(studentId);
        return active != null && active == roomId;
    }
}

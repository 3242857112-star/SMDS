package com.dormitory.modules.accommodation;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/** Integration contract for identity, building, room and visitor modules. All write
 * methods and locks must participate in the accommodation transaction. */
public interface AccommodationDependencies {
    /** Lock and verify an enabled student. Called before acquiring room locks. */
    void lockStudent(long studentId);

    /** Lock buildings first and rooms second, each in ascending ID order. */
    Map<Long, Room> lockRooms(Set<Long> ids);

    /** Refuse checkout, same-room bed change or cross-room transfer while an inside visitor exists.
     * Visitor entry must serialize against the same room/attendance locks. */
    void requireNoInsideVisitors(long studentId, long roomId);

    void cancelPendingVisitors(long accommodationId, long studentId, long roomId, LocalDateTime checkInAt, String reason);

    void changeOccupiedCount(long roomId, int delta);

    record Room(long managerId, int capacity, int occupiedCount, boolean available) {}
}

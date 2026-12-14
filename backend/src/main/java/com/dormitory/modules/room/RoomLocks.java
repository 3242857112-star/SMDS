package com.dormitory.modules.room;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.exception.BusinessException;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.springframework.http.HttpStatus.*;

/** Room owner operations. All participating commands lock building IDs before room IDs. */
@Service
@Profile("db | prod")
public class RoomLocks {
    public record Room(long id, long buildingId, long managerId, int capacity, int occupied,
                       boolean buildingActive, boolean available) {}
    private record Building(long managerId, boolean active) {}

    private final JdbcClient jdbc;

    public RoomLocks(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, Room> lock(Collection<Long> roomIds) {
        WriteChecks.requireWriteTransaction();
        var ids = new TreeSet<>(roomIds);
        var roomBuildings = new LinkedHashMap<Long, Long>();
        for (long id : ids) {
            long buildingId = jdbc.sql("SELECT building_id FROM room WHERE id = ?")
                    .param(id).query(Long.class).optional().orElseThrow(RoomLocks::missing);
            roomBuildings.put(id, buildingId);
        }
        var buildings = new HashMap<Long, Building>();
        for (long id : new TreeSet<>(roomBuildings.values())) {
            buildings.put(id, jdbc.sql("SELECT manager_id, status FROM building WHERE id = ? FOR UPDATE")
                    .param(id).query((row, index) ->
                            new Building(row.getLong(1), "ACTIVE".equals(row.getString(2))))
                    .optional().orElseThrow(RoomLocks::missing));
        }
        var locked = new LinkedHashMap<Long, Room>();
        for (long id : ids) {
            long buildingId = roomBuildings.get(id);
            var building = buildings.get(buildingId);
            var room = jdbc.sql("""
                    SELECT building_id, capacity, occupied_count, status FROM room WHERE id = ? FOR UPDATE
                    """).param(id).query((row, index) -> new Room(id, row.getLong(1), building.managerId(),
                            row.getInt(2), row.getInt(3), building.active(), "AVAILABLE".equals(row.getString(4))))
                    .optional().orElseThrow(RoomLocks::missing);
            if (room.buildingId() != buildingId) {
                throw new BusinessException(CONFLICT, "房间所属楼栋已变化");
            }
            locked.put(id, room);
        }
        TransactionSynchronizationManager.registerSynchronization(new LockedRooms(Map.copyOf(locked)));
        return locked;
    }

    public Room requireLocked(long roomId) {
        WriteChecks.requireWriteTransaction();
        for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof LockedRooms locks && locks.rooms().containsKey(roomId)) {
                return locks.rooms().get(roomId);
            }
        }
        throw new IllegalStateException("Room lock required in the current transaction");
    }

    public void changeOccupiedCount(long roomId, int delta) {
        requireLocked(roomId);
        if (delta != -1 && delta != 1) throw new IllegalArgumentException("Invalid occupancy change");
        String sql = delta == 1 ? """
                UPDATE room SET occupied_count = occupied_count + 1, updated_at = CURRENT_TIMESTAMP(3)
                WHERE id = ? AND occupied_count < capacity
                """ : """
                UPDATE room SET occupied_count = occupied_count - 1, updated_at = CURRENT_TIMESTAMP(3)
                WHERE id = ? AND occupied_count > 0
                """;
        if (jdbc.sql(sql).param(roomId).update() != 1) {
            throw new BusinessException(CONFLICT, "房间人数已变化");
        }
    }

    private static BusinessException missing() {
        return new BusinessException(NOT_FOUND, "房间或楼栋不存在");
    }

    private record LockedRooms(Map<Long, Room> rooms) implements TransactionSynchronization {}
}

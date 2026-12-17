package com.dormitory.modules.room;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

class RoomRepairCycleTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 17, 10, 0);
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private RoomLocks rooms;

    @BeforeEach
    void setup() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        rooms = new RoomLocks(JdbcClient.create(source));
        jdbc.execute("CREATE TABLE building(id BIGINT PRIMARY KEY, manager_id BIGINT, status VARCHAR(20))");
        jdbc.execute("CREATE TABLE room(id BIGINT PRIMARY KEY, building_id BIGINT, capacity INT, occupied_count INT, status VARCHAR(20), updated_at TIMESTAMP)");
        jdbc.execute("""
                CREATE TABLE room_repair_cycle(repair_id BIGINT, start_version BIGINT, room_id BIGINT,
                  original_status VARCHAR(20), started_at TIMESTAMP, finished_at TIMESTAMP,
                  PRIMARY KEY(repair_id,start_version))
                """);
        jdbc.update("INSERT INTO building VALUES (1, 2, 'ACTIVE')");
        jdbc.update("INSERT INTO room VALUES (3, 1, 4, 0, 'AVAILABLE', NULL)");
    }

    private void locked(Runnable action) {
        tx.executeWithoutResult(transaction -> {
            rooms.lock(Set.of(3L));
            action.run();
        });
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM room WHERE id=3", String.class);
    }

    @Test
    void onlyLastRepairRestoresOriginalState() {
        locked(() -> rooms.beginRepairCycle(3, 10, 1, NOW));
        assertEquals("MAINTENANCE", status());
        locked(() -> rooms.beginRepairCycle(3, 11, 1, NOW));
        locked(() -> rooms.finishRepairCycle(3, 10, NOW));
        assertEquals("MAINTENANCE", status());
        locked(() -> rooms.finishRepairCycle(3, 11, NOW));
        assertEquals("AVAILABLE", status());
        locked(() -> rooms.beginRepairCycle(3, 10, 4, NOW.plusMinutes(1)));
        locked(() -> rooms.finishRepairCycle(3, 10, NOW.plusMinutes(2)));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM room_repair_cycle WHERE repair_id=10", Integer.class));
    }

    @Test
    void manualDisableWinsAndDuplicateStartDoesNotOverwriteSnapshot() {
        locked(() -> rooms.beginRepairCycle(3, 10, 1, NOW));
        assertThrows(com.dormitory.exception.BusinessException.class,
                () -> locked(() -> rooms.beginRepairCycle(3, 10, 2, NOW)));
        assertEquals("AVAILABLE", jdbc.queryForObject("SELECT original_status FROM room_repair_cycle", String.class));
        jdbc.update("UPDATE room SET status='DISABLED' WHERE id=3");
        locked(() -> rooms.finishRepairCycle(3, 10, NOW));
        assertEquals("DISABLED", status());
        locked(() -> rooms.beginRepairCycle(3, 11, 1, NOW));
        locked(() -> rooms.finishRepairCycle(3, 11, NOW));
        assertEquals("DISABLED", status());
    }

    @Test
    void failureAfterRoomWriteRollsBackCycleAndStatus() {
        assertThrows(IllegalStateException.class, () -> locked(() -> {
            rooms.beginRepairCycle(3, 10, 1, NOW);
            throw new IllegalStateException("controlled failure");
        }));
        assertEquals("AVAILABLE", status());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM room_repair_cycle", Integer.class));
    }

    @Test
    void preservesPreexistingMaintenanceAndLegacyRepairDoesNotGuessState() {
        jdbc.update("UPDATE room SET status='MAINTENANCE' WHERE id=3");
        locked(() -> rooms.finishRepairCycle(3, 11, NOW));
        locked(() -> rooms.beginRepairCycle(3, 10, 1, NOW));
        locked(() -> rooms.finishRepairCycle(3, 10, NOW));
        assertEquals("MAINTENANCE", status());
    }
}

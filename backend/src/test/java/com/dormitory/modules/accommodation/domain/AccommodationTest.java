package com.dormitory.modules.accommodation.domain;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AccommodationTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 4, 10, 0);

    @Test
    void checksInThenChecksOut() {
        Accommodation active = Accommodation.checkIn(1, 2, 3, START, 4);
        Accommodation closed = active.checkOut(START.plusHours(1), 5);

        assertEquals(Accommodation.Status.ACTIVE, active.status());
        assertNull(active.checkOutAt());
        assertEquals(Accommodation.Status.CHECKED_OUT, closed.status());
        assertEquals(START.plusHours(1), closed.checkOutAt());
        assertEquals(5L, closed.operatorId());
    }

    @Test
    void transfersOutOnlyOnce() {
        Accommodation active = Accommodation.checkIn(1, 2, 3, START, 4);
        Accommodation transferred = active.transferOut(START.plusHours(1), 4);

        assertEquals(Accommodation.Status.TRANSFERRED, transferred.status());
        assertThrows(IllegalStateException.class,
                () -> transferred.checkOut(START.plusHours(2), 4));
    }

    @Test
    void rejectsInvalidBedAndCheckoutBeforeCheckIn() {
        assertThrows(IllegalArgumentException.class,
                () -> Accommodation.checkIn(1, 2, 17, START, 4));
        Accommodation active = Accommodation.checkIn(1, 2, 1, START, 4);
        assertThrows(IllegalArgumentException.class,
                () -> active.checkOut(START.minusSeconds(1), 4));
    }

    @Test
    void usesDatabaseMillisecondPrecision() {
        Accommodation active = Accommodation.checkIn(1, 2, 1, START.plusNanos(123_456_789), 4);

        assertEquals(START.plusNanos(123_000_000), active.checkInAt());
    }
}

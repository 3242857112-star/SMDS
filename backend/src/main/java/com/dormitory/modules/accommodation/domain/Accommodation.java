package com.dormitory.modules.accommodation.domain;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** State carried by one accommodation row throughout its lifetime. */
public record Accommodation(
        Long id,
        long studentId,
        long roomId,
        int bedNo,
        LocalDateTime checkInAt,
        LocalDateTime checkOutAt,
        Status status,
        long operatorId) {

    public enum Status {
        ACTIVE, CHECKED_OUT, TRANSFERRED
    }

    public Accommodation {
        checkInAt = Objects.requireNonNull(checkInAt).truncatedTo(ChronoUnit.MILLIS);
        Objects.requireNonNull(status);
        if (id != null && id <= 0 || studentId <= 0 || roomId <= 0 || operatorId <= 0) {
            throw new IllegalArgumentException("Identifiers must be positive");
        }
        if (bedNo < 1 || bedNo > 16) {
            throw new IllegalArgumentException("Bed number must be between 1 and 16");
        }
        if (checkOutAt != null) {
            checkOutAt = checkOutAt.truncatedTo(ChronoUnit.MILLIS);
        }
        if (status == Status.ACTIVE && checkOutAt != null
                || status != Status.ACTIVE && (checkOutAt == null || checkOutAt.isBefore(checkInAt))) {
            throw new IllegalArgumentException("Invalid accommodation times for status " + status);
        }
    }

    public static Accommodation checkIn(long studentId, long roomId, int bedNo,
                                        LocalDateTime at, long operatorId) {
        return new Accommodation(null, studentId, roomId, bedNo, at, null, Status.ACTIVE, operatorId);
    }

    public Accommodation checkOut(LocalDateTime at, long operatorId) {
        return close(Status.CHECKED_OUT, at, operatorId);
    }

    public Accommodation transferOut(LocalDateTime at, long operatorId) {
        return close(Status.TRANSFERRED, at, operatorId);
    }

    private Accommodation close(Status target, LocalDateTime at, long operatorId) {
        if (status != Status.ACTIVE) {
            throw new IllegalStateException("Only active accommodation can be closed");
        }
        return new Accommodation(id, studentId, roomId, bedNo, checkInAt, at, target, operatorId);
    }
}

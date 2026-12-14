package com.dormitory.modules.accommodation.domain;

import java.time.LocalDateTime;
import java.util.Objects;

/** Append-only audit data for an accommodation operation. */
public record AccommodationLog(
        long accommodationId,
        Long sourceAccommodationId,
        long studentId,
        Long fromRoomId,
        Integer fromBedNo,
        Long toRoomId,
        Integer toBedNo,
        Action action,
        long operatorId,
        LocalDateTime operatedAt,
        String reason) {

    public enum Action {
        CHECK_IN, CHECK_OUT, TRANSFER
    }

    public static AccommodationLog checkIn(Accommodation active, String reason) {
        requireStatus(active, Accommodation.Status.ACTIVE);
        return new AccommodationLog(persistedId(active), null, active.studentId(),
                null, null, active.roomId(), active.bedNo(), Action.CHECK_IN,
                active.operatorId(), active.checkInAt(), validateReason(reason));
    }

    public static AccommodationLog checkOut(Accommodation closed, String reason) {
        requireStatus(closed, Accommodation.Status.CHECKED_OUT);
        return new AccommodationLog(persistedId(closed), null, closed.studentId(),
                closed.roomId(), closed.bedNo(), null, null, Action.CHECK_OUT,
                closed.operatorId(), closed.checkOutAt(), validateReason(reason));
    }

    public static AccommodationLog transfer(Accommodation source, Accommodation target, String reason) {
        requireStatus(source, Accommodation.Status.TRANSFERRED);
        requireStatus(target, Accommodation.Status.ACTIVE);
        long sourceId = persistedId(source);
        long targetId = persistedId(target);
        if (sourceId == targetId || source.studentId() != target.studentId()
                || source.operatorId() != target.operatorId()
                || !source.checkOutAt().equals(target.checkInAt())
                || (source.roomId() == target.roomId() && source.bedNo() == target.bedNo())) {
            throw new IllegalArgumentException("Invalid accommodation transfer");
        }
        return new AccommodationLog(targetId, sourceId, target.studentId(),
                source.roomId(), source.bedNo(), target.roomId(), target.bedNo(), Action.TRANSFER,
                target.operatorId(), target.checkInAt(), validateReason(reason));
    }

    private static void requireStatus(Accommodation record, Accommodation.Status expected) {
        if (record.status() != expected) {
            throw new IllegalArgumentException("Expected accommodation status " + expected);
        }
    }

    private static long persistedId(Accommodation record) {
        return Objects.requireNonNull(record.id(), "Accommodation must have a database ID");
    }

    private static String validateReason(String reason) {
        String value = Objects.requireNonNull(reason, "Reason is required").strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > 255) {
            throw new IllegalArgumentException("Reason must contain between 1 and 255 characters");
        }
        return value;
    }
}

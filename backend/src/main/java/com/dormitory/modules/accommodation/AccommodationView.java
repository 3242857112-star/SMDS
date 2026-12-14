package com.dormitory.modules.accommodation;

import java.time.LocalDateTime;
import com.dormitory.common.ApiIds;
import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;

record AccommodationView(String id, String studentId, String roomId, int bedNo, LocalDateTime checkInAt,
                         LocalDateTime checkOutAt, Accommodation.Status status, String operatorId,
                         String studentName, String studentNumber, String buildingName, String roomNo) {
    static AccommodationView from(Accommodation source) {
        return new AccommodationView(ApiIds.format(source.id()), ApiIds.format(source.studentId()),
                ApiIds.format(source.roomId()), source.bedNo(), source.checkInAt(), source.checkOutAt(),
                source.status(), ApiIds.format(source.operatorId()), null, null, null, null);
    }

    static AccommodationView from(AccommodationMapper.Listing source) {
        return new AccommodationView(ApiIds.format(source.id()), ApiIds.format(source.studentId()),
                ApiIds.format(source.roomId()), source.bedNo(), source.checkInAt(), source.checkOutAt(),
                source.status(), ApiIds.format(source.operatorId()), source.studentName(), source.studentNumber(),
                source.buildingName(), source.roomNo());
    }

    record Log(String accommodationId, String sourceAccommodationId, String studentId, String fromRoomId,
               Integer fromBedNo, String toRoomId, Integer toBedNo, AccommodationLog.Action action,
               String operatorId, LocalDateTime operatedAt, String reason) {
        static Log from(AccommodationLog row) {
            return new Log(ApiIds.format(row.accommodationId()), optionalId(row.sourceAccommodationId()),
                    ApiIds.format(row.studentId()), optionalId(row.fromRoomId()), row.fromBedNo(),
                    optionalId(row.toRoomId()), row.toBedNo(), row.action(), ApiIds.format(row.operatorId()),
                    row.operatedAt(), row.reason());
        }
    }

    private static String optionalId(Long id) { return id == null ? null : ApiIds.format(id); }
}

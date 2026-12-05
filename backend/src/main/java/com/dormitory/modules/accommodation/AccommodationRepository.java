package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import java.sql.Timestamp;

import java.util.List;
import java.util.Optional;

final class AccommodationRepository {
    private static final String RECORD_COLUMNS = """
            SELECT a.id, a.student_id, a.room_id, a.bed_no, a.check_in_at,
                   a.check_out_at, a.status, a.operator_id
              FROM accommodation a
            """;
    private final JdbcClient jdbc;

    AccommodationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Accommodation> list(AccommodationAccess.Actor actor, int limit, long offset) {
        return scoped(RECORD_COLUMNS, actor)
                .param("limit", limit).param("offset", offset)
                .query(Accommodation.class).list();
    }

    long count(AccommodationAccess.Actor actor) {
        return jdbc.sql("SELECT COUNT(*) FROM accommodation a WHERE " + scope(actor))
                .param("actor", actor.id()).query(Long.class).single();
    }

    Optional<Accommodation> find(AccommodationAccess.Actor actor, long id) {
        return jdbc.sql(RECORD_COLUMNS + " WHERE a.id = :id AND " + scope(actor))
                .param("actor", actor.id()).param("id", id)
                .query(Accommodation.class).optional();
    }

    List<AccommodationLog> logs(AccommodationAccess.Actor actor, long id) {
        return jdbc.sql("""
                SELECT l.accommodation_id, l.source_accommodation_id, l.student_id,
                       l.from_room_id, l.from_bed_no, l.to_room_id, l.to_bed_no,
                       l.action, l.operator_id, l.operated_at, l.reason
                  FROM accommodation_log l JOIN accommodation a ON a.id = l.accommodation_id
                 WHERE l.accommodation_id = :id AND
                """ + scope(actor) + " ORDER BY l.operated_at DESC, l.id DESC")
                .param("actor", actor.id()).param("id", id).query(AccommodationLog.class).list();
    }

    boolean activeStudent(long studentId) {
        return jdbc.sql("SELECT id FROM accommodation WHERE active_student_id = :student")
                .param("student", studentId).query(Long.class).optional().isPresent();
    }

    boolean occupied(long roomId, int bedNo) {
        return jdbc.sql("""
                SELECT id FROM accommodation WHERE active_room_id = :room AND active_bed_no = :bed
                """).param("room", roomId).param("bed", bedNo)
                .query(Long.class).optional().isPresent();
    }

    Accommodation insert(Accommodation row) {
        var key = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO accommodation (student_id, room_id, bed_no, check_in_at, status, operator_id)
                VALUES (:student, :room, :bed, :at, 'ACTIVE', :operator)
                """).param("student", row.studentId()).param("room", row.roomId())
                .param("bed", row.bedNo()).param("at", Timestamp.valueOf(row.checkInAt()))
                .param("operator", row.operatorId()).update(key, "id");
        return new Accommodation(key.getKey().longValue(), row.studentId(), row.roomId(),
                row.bedNo(), row.checkInAt(), null, row.status(), row.operatorId());
    }

    boolean close(Accommodation row) {
        return jdbc.sql("""
                UPDATE accommodation
                   SET status = :status, check_out_at = :at, operator_id = :operator,
                       updated_at = :at
                 WHERE id = :id AND status = 'ACTIVE'
                """).param("status", row.status().name())
                .param("at", Timestamp.valueOf(row.checkOutAt()))
                .param("operator", row.operatorId()).param("id", row.id()).update() == 1;
    }

    void append(AccommodationLog log) {
        jdbc.sql("""
                INSERT INTO accommodation_log (accommodation_id, source_accommodation_id,
                    student_id, from_room_id, from_bed_no, to_room_id, to_bed_no,
                    action, operator_id, operated_at, reason)
                VALUES (:record, :source, :student, :fromRoom, :fromBed, :toRoom, :toBed,
                    :action, :operator, :at, :reason)
                """).param("record", log.accommodationId()).param("source", log.sourceAccommodationId())
                .param("student", log.studentId())
                .param("fromRoom", log.fromRoomId()).param("fromBed", log.fromBedNo())
                .param("toRoom", log.toRoomId()).param("toBed", log.toBedNo())
                .param("action", log.action().name()).param("operator", log.operatorId())
                .param("at", Timestamp.valueOf(log.operatedAt())).param("reason", log.reason()).update();
    }

    private JdbcClient.StatementSpec scoped(String select, AccommodationAccess.Actor actor) {
        return jdbc.sql(select + " WHERE " + scope(actor)
                + " ORDER BY a.check_in_at DESC, a.id DESC LIMIT :limit OFFSET :offset")
                .param("actor", actor.id());
    }

    private static String scope(AccommodationAccess.Actor actor) {
        return switch (actor.role()) {
            case ADMIN -> ":actor > 0";
            case STUDENT -> "a.student_id = :actor";
            case DORM_MANAGER -> """
                    EXISTS (SELECT 1 FROM room r JOIN building b ON b.id = r.building_id
                            WHERE r.id = a.room_id AND b.manager_id = :actor)
                    """;
        };
    }
}

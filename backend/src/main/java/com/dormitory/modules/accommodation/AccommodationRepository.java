package com.dormitory.modules.accommodation;

import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import org.springframework.jdbc.core.simple.JdbcClient;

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

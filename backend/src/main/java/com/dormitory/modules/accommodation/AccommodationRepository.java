package com.dormitory.modules.accommodation;

import java.util.List;
import java.util.Optional;
import com.dormitory.common.transaction.WriteChecks;
import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import com.dormitory.security.scope.ScopeFilter;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

@Repository
@Profile("db | prod")
class AccommodationRepository {
    private final AccommodationMapper mapper;

    AccommodationRepository(AccommodationMapper mapper) { this.mapper = mapper; }

    List<AccommodationMapper.Listing> list(AccommodationAccess.Actor actor, int limit, long offset, boolean ascending, AccommodationMapper.Filter filter) {
        return mapper.list(scope(actor), limit, offset, ascending, filter);
    }

    long count(AccommodationAccess.Actor actor, AccommodationMapper.Filter filter) { return mapper.count(scope(actor), filter); }

    Optional<Accommodation> find(AccommodationAccess.Actor actor, long id) {
        return Optional.ofNullable(mapper.find(scope(actor), id));
    }

    List<AccommodationLog> logs(AccommodationAccess.Actor actor, long id) { return mapper.logs(scope(actor), id); }

    boolean activeStudent(long studentId) { return mapper.activeRoom(studentId) != null; }

    boolean occupied(long roomId, int bedNo) { return mapper.occupied(roomId, bedNo); }

    Accommodation insert(Accommodation row) {
        var insert = new AccommodationMapper.Insert(row);
        if (mapper.insert(insert) != 1 || insert.id == null) throw new IllegalStateException("Accommodation insert failed");
        return new Accommodation(insert.id, row.studentId(), row.roomId(), row.bedNo(), row.checkInAt(), null,
                row.status(), row.operatorId());
    }

    boolean close(Accommodation row) { return mapper.close(row) == 1; }

    void append(AccommodationLog log) { WriteChecks.exactlyOne(mapper.append(log)); }

    private static ScopeFilter scope(AccommodationAccess.Actor actor) {
        return switch (actor.role()) {
            case ADMIN -> new ScopeFilter(true, null, null);
            case STUDENT -> new ScopeFilter(false, actor.id(), null);
            case DORM_MANAGER -> new ScopeFilter(false, null, actor.id());
        };
    }
}

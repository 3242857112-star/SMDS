package com.dormitory.modules.accommodation;

import java.util.List;
import com.dormitory.modules.accommodation.domain.Accommodation;
import com.dormitory.modules.accommodation.domain.AccommodationLog;
import com.dormitory.security.scope.ScopeFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AccommodationMapper {
    final class Insert {
        Long id;
        final Accommodation row;
        Insert(Accommodation row) { this.row = row; }
    }

    record Listing(long id, long studentId, long roomId, int bedNo, java.time.LocalDateTime checkInAt,
                   java.time.LocalDateTime checkOutAt, Accommodation.Status status, long operatorId,
                   String studentName, String studentNumber, String buildingName, String roomNo) {}

    record Filter(Long studentId, Long buildingId, Accommodation.Status status) {}

    List<Listing> list(@Param("scope") ScopeFilter scope, @Param("limit") int limit,
                             @Param("offset") long offset, @Param("ascending") boolean ascending, @Param("filter") Filter filter);
    long count(@Param("scope") ScopeFilter scope, @Param("filter") Filter filter);
    Accommodation find(@Param("scope") ScopeFilter scope, @Param("id") long id);
    List<AccommodationLog> logs(@Param("scope") ScopeFilter scope, @Param("id") long id);
    Long activeRoom(@Param("student") long student);
    Long roomForActiveStay(@Param("id") long id, @Param("student") long student, @Param("lock") boolean lock);
    Long lockActiveRoom(@Param("student") long student);
    boolean occupied(@Param("room") long room, @Param("bed") int bed);
    int insert(Insert insert);
    int close(Accommodation row);
    int append(AccommodationLog log);
}

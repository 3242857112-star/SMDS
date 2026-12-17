package com.dormitory.modules.visitor;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface VisitorMapper {
    enum Status { REGISTERED, INSIDE, LEFT, CANCELLED }

    record Key(long id, long studentId, long roomId, Status status, long version, LocalDateTime enteredAt, Long accommodationId) {}

    record Row(long id, String visitorName, String phone, long studentId, String studentName, long roomId,
               String roomNo, long buildingId, String buildingName, long managerId, String purpose,
               LocalDateTime expectedAt, LocalDateTime enteredAt, LocalDateTime leftAt, Status status,
               long registeredBy, String registeredByName, long version, LocalDateTime createdAt,
               LocalDateTime updatedAt, LocalDateTime cancelledAt, Long cancelledBy,
               String cancelledByName, String cancelReason, Long accommodationId) {}

    record Log(long id, long visitorId, long operatorId, String operatorName, String action,
               LocalDateTime operatedAt, String remark, LocalDateTime createdAt) {}

    record Filter(Long selfId, Long managerId, Status status, Long studentId, Long roomId, Long buildingId,
                  LocalDateTime expectedFrom, LocalDateTime expectedTo, String visitorNameLike) {}

    record Duplicate(long accommodationId, long studentId, long roomId, String visitorName, String phone,
                     LocalDateTime expectedAt, Long excludedId) {
        Duplicate(long accommodationId, long studentId, long roomId, String visitorName, String phone, LocalDateTime expectedAt) {
            this(accommodationId, studentId, roomId, visitorName, phone, expectedAt, null);
        }
    }

    final class Draft {
        private Long id;
        public final Duplicate visit;
        public final String purpose;
        public final long registeredBy;
        public final LocalDateTime now;

        Draft(Duplicate visit, String purpose, long registeredBy, LocalDateTime now) {
            this.visit = visit;
            this.purpose = purpose;
            this.registeredBy = registeredBy;
            this.now = now;
        }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Duplicate getVisit() { return visit; }
        public String getPurpose() { return purpose; }
        public long getRegisteredBy() { return registeredBy; }
        public LocalDateTime getNow() { return now; }
    }

    List<Row> list(@Param("filter") Filter filter, @Param("page") VisitorPorts.Page page);
    long count(@Param("filter") Filter filter);
    Key locate(@Param("id") long id);
    Key lock(@Param("id") long id);
    Row detail(@Param("id") long id);
    List<Log> logs(@Param("id") long id);
    Long lockDuplicate(Duplicate criteria);
    int insert(Draft draft);
    int updateDetails(@Param("old") Key old, @Param("visit") Duplicate visit,
                      @Param("purpose") String purpose, @Param("now") LocalDateTime now);
    int transition(@Param("old") Key old, @Param("next") Status next, @Param("now") LocalDateTime now,
                   @Param("operator") long operator, @Param("reason") String reason);
    int appendLog(@Param("id") long id, @Param("operator") long operator, @Param("action") String action,
                  @Param("now") LocalDateTime now, @Param("remark") String remark);
    Long lockInside(@Param("roomId") long roomId, @Param("studentId") Long studentId);
    List<Key> lockRegisteredForStay(@Param("accommodationId") long accommodationId);
    List<Key> lockRoomLifecycleRows(@Param("roomId") long roomId);
}

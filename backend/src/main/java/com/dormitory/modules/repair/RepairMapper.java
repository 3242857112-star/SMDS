package com.dormitory.modules.repair;

import java.time.LocalDateTime;
import java.util.List;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.security.scope.ScopeFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface RepairMapper {
    enum Status { SUBMITTED, PROCESSING, PENDING_CONFIRM, REOPENED, COMPLETED, CANCELLED }

    record Row(long id, long studentId, long roomId, long managerId, String category, String title,
               String description, List<String> imageUrls, Status status, Long handlerId,
               LocalDateTime submittedAt, LocalDateTime processedAt, LocalDateTime completedAt, long version,
               String studentName, String buildingName, String roomNo, String handlerName) {}
    record Log(long id, long operatorId, String action, String note, Status beforeStatus, Status afterStatus,
               LocalDateTime operatedAt) {}
    record Change(long id, long version, Status before, Status after, Long handler, LocalDateTime processed,
                  LocalDateTime completed, LocalDateTime now) {}
    record Event(long id, long operator, String action, String note, Status before, Status after, LocalDateTime at) {}

    final class Draft {
        Long id;
        final long studentId;
        final long roomId;
        final RepairController.Create input;
        final LocalDateTime now;

        Draft(long studentId, long roomId, RepairController.Create input, LocalDateTime now) {
            this.studentId = studentId;
            this.roomId = roomId;
            this.input = input;
            this.now = now;
        }
    }

    IPage<Row> list(Page<Row> page, @Param("scope") ScopeFilter scope, @Param("status") Status status);
    Row detail(@Param("id") long id);
    Row lock(@Param("id") long id);
    List<Log> logs(@Param("id") long id);
    int insert(Draft draft);
    int updateDetails(@Param("id") long id, @Param("version") long version,
                      @Param("input") RepairController.Create input, @Param("now") LocalDateTime now);
    int transition(Change change);
    int append(Event event);
}

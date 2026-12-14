package com.dormitory.modules.room;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.security.scope.ScopeFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface RoomMapper {
    record Row(long id, long buildingId, long managerId, String buildingName, String roomNo, int floorNo,
               String roomType, int capacity, int occupiedCount, String status,
               LocalDateTime createdAt, LocalDateTime updatedAt) {}

    record Building(long managerId, String status) {}

    final class Draft {
        Long id;
        final long buildingId;
        final RoomInput input;
        final LocalDateTime now;

        Draft(Long id, long buildingId, RoomInput input, LocalDateTime now) {
            this.id = id;
            this.buildingId = buildingId;
            this.input = input;
            this.now = now;
        }
    }

    IPage<Row> list(Page<Row> page, @Param("scope") ScopeFilter scope, @Param("building") Long building);
    Row detail(@Param("id") long id);
    boolean studentLivesHere(@Param("id") long id, @Param("student") long student);
    Building lockBuilding(@Param("id") long id);
    int largestActiveBed(@Param("id") long id);
    int insert(Draft draft);
    int update(Draft draft);
    int status(@Param("id") long id, @Param("status") String status, @Param("now") LocalDateTime now);
}

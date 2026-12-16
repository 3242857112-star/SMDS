package com.dormitory.modules.building;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.dormitory.security.scope.ScopeFilter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface BuildingMapper {
    record Row(long id, String code, String name, String address, long managerId, String status,
               LocalDateTime createdAt, LocalDateTime updatedAt, String managerName) {}

    IPage<Row> list(Page<Row> page, @Param("scope") ScopeFilter scope, @Param("code") String code);
    Row detail(@Param("id") long id);
    Row lock(@Param("id") long id);
    boolean studentLivesHere(@Param("id") long id, @Param("student") long student);
    boolean hasUsableRooms(@Param("id") long id);
    boolean hasOccupiedRooms(@Param("id") long id);
    String lockManager(@Param("id") long id);
    int countByCode(@Param("code") String code, @Param("excludeId") Long excludeId);
    int insert(BuildingWrite row);
    int update(BuildingWrite row);
    int disable(@Param("id") long id, @Param("now") LocalDateTime now);
}

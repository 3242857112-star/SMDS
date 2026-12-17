package com.dormitory.modules.visitor;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;
import com.dormitory.common.ApiIds;
import com.dormitory.common.page.PageRequest;
import com.dormitory.common.time.BusinessTime;
import com.dormitory.identity.StudentLockService;
import com.dormitory.exception.BusinessException;
import com.dormitory.modules.room.RoomLocks;
import com.dormitory.modules.accommodation.ActiveResidence;
import com.dormitory.security.CurrentUser;
import com.dormitory.security.scope.DataScope;
import com.dormitory.security.scope.DataScopeService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;


@Configuration(proxyBeanMethods = false)
@Profile("db | prod")
class VisitorIntegration {
    @Bean
    VisitorPorts visitorPorts(CurrentUser user, DataScopeService scopes, RoomLocks rooms, StudentLockService students, ActiveResidence residence) {
        return new IntegratedPorts(user, scopes, rooms, students, residence);
    }

    @Bean
    VisitorService visitorService(VisitorPorts ports, VisitorMapper mapper) {
        return new VisitorService(ports, mapper);
    }

    @Bean
    VisitorLifecycleService visitorLifecycleService(VisitorPorts ports, VisitorMapper mapper) {
        return new VisitorLifecycleService(ports, mapper);
    }

    private record IntegratedPorts(CurrentUser user, DataScopeService scopes, RoomLocks rooms, StudentLockService students, ActiveResidence residence)
            implements VisitorPorts {
        public Actor requireActor() {
            var scope = scopes.forCurrentUser();
            return new Actor(user.require().id(), scope instanceof DataScope.Self ? Scope.SELF
                    : scope instanceof DataScope.ManagedBuildings ? Scope.MANAGED_BUILDINGS : Scope.ALL);
        }

        public long parseId(String id) { return ApiIds.parse(id); }

        public Page page(Long pageNum, Integer pageSize, String sort, String direction) {
            var request = new PageRequest(pageNum, pageSize, sort, direction);
            return new Page(request.pageNum(), request.pageSize(), "ASC".equals(request.direction()));
        }

        public LocalDateTime parseTime(String text) {
            try {
                return BusinessTime.parse(text);
            } catch (DateTimeParseException invalid) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "日期时间格式无效");
            }
        }

        public String formatTime(LocalDateTime time) { return BusinessTime.format(time); }
        public LocalDateTime now() { return BusinessTime.now(); }

        public boolean lockStudent(long studentId) {
            return students.lockStudentAndCheckActive(studentId);
        }
        public Long locateStay(long accommodationId, long studentId) {
            return residence.locateStay(accommodationId, studentId);
        }

        public boolean matchesLockedStay(long accommodationId, long studentId, long roomId) {
            return residence.matchesLockedStay(accommodationId, studentId, roomId);
        }

        public Room lockRoom(long roomId) { return snapshot(rooms.lock(Set.of(roomId)).get(roomId)); }

        public boolean lockAndCheckActiveAccommodation(long studentId, long roomId) {
            return residence.matchesLockedRoom(studentId, roomId);
        }

        public Room requireLockedRoom(long roomId) { return snapshot(rooms.requireLocked(roomId)); }

        private static Room snapshot(RoomLocks.Room room) {
            return new Room(room.id(), room.managerId(), room.buildingActive(), room.available());
        }
    }
}

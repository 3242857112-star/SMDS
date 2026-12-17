package com.dormitory.modules.accommodation;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.StudentLockService;
import com.dormitory.modules.room.RoomLocks;
import com.dormitory.modules.visitor.VisitorLifecycleService;
import com.dormitory.security.CurrentUser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@Profile("db | prod")
class AccommodationIntegration {
    @Bean
    AccommodationCommands accommodationCommands(AccommodationRepository repository,
                                                AccommodationDependencies dependencies,
                                                PlatformTransactionManager manager) {
        var transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return new AccommodationCommands(repository, dependencies, transaction);
    }

    @Bean
    AccommodationAccess accommodationAccess(CurrentUser currentUser) {
        return () -> {
            var user = currentUser.require();
            return new AccommodationAccess.Actor(user.id(), AccommodationAccess.Role.valueOf(user.role().name()));
        };
    }

    @Bean
    AccommodationDependencies accommodationDependencies(StudentLockService students, RoomLocks rooms,
                                                       VisitorLifecycleService visitors) {
        return new AccommodationDependencies() {
            public void lockStudent(long studentId) { students.lockActiveStudents(Set.of(studentId)); }

            public Map<Long, Room> lockRooms(Set<Long> ids) {
                return rooms.lock(ids).values().stream().collect(Collectors.toMap(RoomLocks.Room::id, room ->
                        new Room(room.managerId(), room.capacity(), room.occupied(),
                                room.buildingActive() && room.available())));
            }

            public void requireNoInsideVisitors(long studentId, long roomId) {
                if (visitors.hasInsideForStudentInRoom(studentId, roomId)) {
                    throw new BusinessException(HttpStatus.CONFLICT, "请先办理访客离场");
                }
            }

            public void cancelPendingVisitors(long accommodationId, long studentId, long roomId, LocalDateTime checkInAt, String reason) {
                visitors.cancelRegisteredForStay(accommodationId, studentId, roomId, checkInAt, reason);
            }

            public void changeOccupiedCount(long roomId, int delta) { rooms.changeOccupiedCount(roomId, delta); }
        };
    }
}

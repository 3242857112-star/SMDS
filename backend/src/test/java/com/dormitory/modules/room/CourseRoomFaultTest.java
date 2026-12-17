package com.dormitory.modules.room;

import java.sql.Connection;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.*;
import com.dormitory.security.scope.ResourceAccessService;
import com.dormitory.modules.visitor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CourseRoomFaultTest {
    @Test void failureBetweenCancellationAndStatusRollsBackAndReleases() throws Exception {
        DataSource source=mock(DataSource.class);
        Connection connection=mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        var manager=new DataSourceTransactionManager(source);
        var mapper=mock(RoomMapper.class);
        var locks=mock(RoomLocks.class);
        var visits=mock(VisitorMapper.class);
        var ports=mock(VisitorPorts.class);
        var lifecycle=new VisitorLifecycleService(ports,visits);
        var service=new RoomService(mapper,locks,mock(ResourceAccessService.class),lifecycle);
        var now=java.time.LocalDateTime.now();
        when(locks.lock(Set.of(4L))).thenReturn(Map.of(4L,new RoomLocks.Room(4,1,2,4,0,true,true)));
        when(mapper.detail(4)).thenReturn(new RoomMapper.Row(4,1,2,"A","401",4,"STANDARD",4,0,"AVAILABLE",now,now));
        when(ports.requireLockedRoom(4)).thenReturn(new VisitorPorts.Room(4,2,true,true));
        when(ports.requireActor()).thenReturn(new VisitorPorts.Actor(2,VisitorPorts.Scope.MANAGED_BUILDINGS));
        when(ports.now()).thenReturn(now);
        var old=new VisitorMapper.Key(7,3,4,VisitorMapper.Status.REGISTERED,0,null,null);
        when(visits.lockRoomLifecycleRows(4)).thenReturn(List.of(old));
        var state=new AtomicReference<>("REGISTERED");
        when(visits.transition(old,VisitorMapper.Status.CANCELLED,now,2,"房间停用")).thenAnswer(call->{
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            state.set("CANCELLED");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                @Override public void afterCompletion(int status){
                    if(status==STATUS_ROLLED_BACK)state.set("REGISTERED");
                }
            });
            return 1;
        });
        when(mapper.status(eq(4L),eq("DISABLED"),any())).thenAnswer(call->{
            assertEquals("CANCELLED",state.get());
            throw new IllegalStateException("CONTROLLED_ROLLBACK");
        });
        var error=assertThrows(IllegalStateException.class,()->new TransactionTemplate(manager)
            .executeWithoutResult(s->service.changeStatus("4","DISABLED")));
        assertEquals("CONTROLLED_ROLLBACK",error.getMessage());
        assertEquals("REGISTERED",state.get());
        assertEquals("AVAILABLE",mapper.detail(4).status());
        var order=inOrder(connection);
        order.verify(connection).rollback();order.verify(connection).close();
        verify(connection,never()).commit();
        assertFalse(TransactionSynchronizationManager.hasResource(source));
        System.out.println("ROOM_FAULT cancelled-before-status=true rollback=true connectionReleased=true fixture=double");
    }
}

package com.dormitory.foundation.support;

import com.dormitory.modules.room.RoomLocks;
import java.sql.SQLException;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import static org.junit.jupiter.api.Assertions.*;

class MoveTraceTest {
    @Test void recordsIncrementAndFailureWithoutRetryOrSecrets() {
        var lines = new ArrayList<String>();
        var problem = new DataAccessResourceFailureException("private-message",
                new SQLException("synthetic-secret", "22003", 1690));
        var calls = new ArrayList<Integer>();
        RoomLocks target = new Stub(calls, problem);
        var proxy = (RoomLocks)new MoveTrace(lines::add).postProcessAfterInitialization(target,"roomLocks");
        proxy.changeOccupiedCount(1,1);
        assertSame(problem, assertThrows(DataAccessResourceFailureException.class,
            () -> proxy.changeOccupiedCount(2,-1)));
        assertEquals(java.util.List.of(1,-1),calls);
        assertEquals(java.util.List.of("COUNT case=seed INCREMENT BEGIN","COUNT case=seed INCREMENT rows=1",
            "COUNT case=seed DECREMENT BEGIN","COUNT case=seed DECREMENT SQL code=1690 state=22003"),lines);
        assertEquals("NON_SQL",MoveTrace.failure(new IllegalStateException("private-message")));
    }
    static class Stub extends RoomLocks {
        final ArrayList<Integer> calls;
        final RuntimeException problem;
        Stub(ArrayList<Integer> calls,RuntimeException problem){super(null);this.calls=calls;this.problem=problem;}
        @Override public void changeOccupiedCount(long id,int delta){
            calls.add(delta);
            if(delta<0)throw problem;
        }
    }
}

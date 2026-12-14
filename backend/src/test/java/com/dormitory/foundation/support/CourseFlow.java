package com.dormitory.foundation.support;
import static com.dormitory.foundation.support.CourseTarget.check;

final class CourseFlow {
    enum State { PRECHECK, AUTHORIZED, INITIALIZING, READY, RUNNING, STOP_REQUESTED, DRAINING,
        CLOSED, LOCKED, CLEANUP_READY, CLEANUP_COMMITTED, VERIFIED_ZERO, BLOCKED, UNKNOWN }
    private State state=State.PRECHECK;
    private final SyntheticDataLedger log;
    CourseFlow(SyntheticDataLedger log){this.log=log;log.event("STATE PRECHECK");}
    synchronized void move(State next){
        check(state!=State.UNKNOWN&&state!=State.BLOCKED&&state!=State.VERIFIED_ZERO);
        check(next!=State.STOP_REQUESTED&&next!=State.CLOSED);
        check(next==State.BLOCKED||next==State.UNKNOWN||
            (next.ordinal()==state.ordinal()+1&&next!=State.CLEANUP_READY));
        state=next;log.event("STATE "+state);
    }
    synchronized void confirmClosed()throws Exception{
        check(state==State.RUNNING);
        log.requireClosed();
        state=State.CLOSED;log.event("STATE CLOSED");
    }
    synchronized void approve(boolean reviewed)throws Exception{
        check(state==State.LOCKED&&reviewed);
        log.owned();
        state=State.CLEANUP_READY;log.event("STATE CLEANUP_READY");
    }
    synchronized void clean(SyntheticDataLedger.Store store)throws Exception{
        check(state==State.CLEANUP_READY);
        try{log.clean(store);move(State.CLEANUP_COMMITTED);}
        catch(Exception e){move(State.UNKNOWN);throw e;}
    }
}

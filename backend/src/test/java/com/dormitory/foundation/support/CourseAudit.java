package com.dormitory.foundation.support;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.*;
import org.apache.ibatis.plugin.*;
import org.springframework.transaction.support.*;
import static com.dormitory.foundation.support.CourseTarget.check;

@Intercepts(@Signature(type=Executor.class,method="update",args={MappedStatement.class,Object.class}))
final class CourseAudit implements Interceptor {
    private static final ThreadLocal<Boolean> injected=new ThreadLocal<>();
    static boolean consumeFault(){boolean hit=Boolean.TRUE.equals(injected.get());injected.remove();return hit;}
    private final SyntheticDataLedger ledger;
    private final ThreadLocal<java.sql.Connection> cancellation=new ThreadLocal<>();
    private final AtomicReference<String> fault=new AtomicReference<>();
    CourseAudit(SyntheticDataLedger l){ledger=l;}
    private final Set<String> rolled=java.util.concurrent.ConcurrentHashMap.newKeySet();
    void verifyFaults(String stage){
        check(fault.get()==null);
        if(stage.equals("ROOM_DISABLE"))check(rolled.contains("RoomMapper.status"));
        if(stage.equals("ROLLBACK_LOGS"))check(rolled.containsAll(Set.of("VisitorMapper.appendLog","RepairMapper.append","AccommodationMapper.append")));
    }
    void arm(String target){
        check(Set.of("RoomMapper.status","VisitorMapper.appendLog","RepairMapper.append","AccommodationMapper.append").contains(target));
        check(fault.compareAndSet(null,target));
    }
    static final class ControlledFault extends IllegalStateException {
        ControlledFault(){super("CONTROLLED_ROLLBACK");}
    }
    void checkpoint(String target){
        String armed=fault.get();
        if(target.equals(armed)&&fault.compareAndSet(armed,null)){
            var error=new ControlledFault();
            var test=CourseEvidence.fault(target,error);
            injected.set(true);
            ledger.event("FAULT "+target+" "+CourseEvidence.caseId());
            if(TransactionSynchronizationManager.isSynchronizationActive()){
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                    @Override public void afterCompletion(int status){
                        ledger.event("FAULT_TX "+target+" "+status);
                        if(status==STATUS_ROLLED_BACK){
                            rolled.add(target);
                            if(test!=null)test.rolled=true;
                        }else ledger.event("UNKNOWN FAULT_TX");
                    }
                });
            }
            throw error;
        }
    }
    @Override public Object intercept(Invocation inv)throws Throwable{
        var ms=(MappedStatement)inv.getArgs()[0];
        var id=ms.getId();
        String source=id.substring(id.lastIndexOf('.',id.lastIndexOf('.')-1)+1);
        var c=((Executor)inv.getTarget()).getTransaction().getConnection();
        check(TransactionSynchronizationManager.isActualTransactionActive() &&
            TransactionSynchronizationManager.isSynchronizationActive() && !c.getAutoCommit());
        String caseId=CourseEvidence.caseId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCompletion(int status){
                CourseEvidence.transaction(status);
                ledger.event((status==STATUS_UNKNOWN?"UNKNOWN":"TX")+" "+caseId+" "+source+" "+status);
            }
        });
        var table=ms.getBoundSql(inv.getArgs()[1]).getSql().strip().split("\\s+");
        boolean insert=ms.getSqlCommandType()==SqlCommandType.INSERT;
        check(insert||ms.getSqlCommandType()==SqlCommandType.UPDATE);
        String t=table[insert?2:1].split("\\(")[0];
        check(SyntheticDataLedger.KEYS.containsKey(t)&&!t.equals("sys_user"));
        if(source.equals("RoomMapper.status")&&!"DISABLED".equals(((Map<?,?>)inv.getArgs()[1]).get("status"))){
            check(!source.equals(fault.get()));
        }
        if(source.equals(fault.get())&&source.equals("RoomMapper.status")){
            check(cancellation.get()!=null&&cancellation.get()==c);
        }
        if(source.equals(fault.get()))CourseEvidence.independent(CourseOperator.single(c,"SELECT CONNECTION_ID()"));
        checkpoint(source);
        Object result;
        try {
            result=inv.proceed();
        } catch(Throwable error) {
            if(source.startsWith("AccommodationMapper."))
                ledger.event("MAPPER case="+caseId+" "+source+" "+MoveTrace.failure(error));
            throw error;
        }
        if(source.equals("VisitorMapper.transition") && Integer.valueOf(1).equals(result) &&
            "CANCELLED".equals(String.valueOf(((Map<?,?>)inv.getArgs()[1]).get("next")))){
            cancellation.set(c);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                @Override public void afterCompletion(int status){cancellation.remove();}
            });
        }
        ledger.event("WRITE "+source+" rows="+result+" conn="+CourseOperator.single(c,"SELECT CONNECTION_ID()"));
        if(insert){
            check(Integer.valueOf(1).equals(result));
            long pk=Long.parseLong(CourseOperator.single(c,"SELECT LAST_INSERT_ID()"));
            var entry=ledger.capture(c,t,pk,source);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                @Override public void afterCompletion(int status){
                    if(status==STATUS_UNKNOWN) ledger.event("UNKNOWN "+entry.key());
                    else ledger.settle(entry,status==STATUS_COMMITTED);
                }
            });
        }
        return result;
    }
}

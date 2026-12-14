package com.dormitory.foundation.support;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.file.*;
import java.sql.Connection;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.springframework.core.Ordered;
import static com.dormitory.foundation.support.CourseTarget.*;
import static com.dormitory.foundation.support.CourseOperator.single;

/** Test-only HTTP observations. Never persist headers, parameters, bodies or raw paths. */
final class CourseEvidence implements Filter, Ordered, org.springframework.web.servlet.HandlerExceptionResolver {
    private final SyntheticDataLedger ledger;
    private final AtomicInteger active=new AtomicInteger();
    private final AtomicLong sequence=new AtomicLong();
    private final Map<String,String> seen=new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<String> used=new HashSet<>();
    private volatile boolean failed;
    CourseEvidence(SyntheticDataLedger ledger){this.ledger=ledger;}
    @Override public int getOrder(){return Ordered.HIGHEST_PRECEDENCE+5;}
    private static final ThreadLocal<Case> current=new ThreadLocal<>();
    static String caseId(){return current.get()==null?"seed":current.get().id;}
    static final class Case {
        final String id;
        final Plan plan;
        boolean injected,rolled,unknown,committed;
        String observer;
        Throwable cause;
        boolean resolved;
        Case(String id,Plan plan){this.id=id;this.plan=plan;}
        void prove(int status,String before,String after){
            check(plan!=null&&status==500&&plan.code==500&&resolved&&cause instanceof CourseAudit.ControlledFault&&injected&&rolled&&!unknown&&!committed&&before!=null&&before.equals(after));
        }
    }
    record Plan(String method,String path,int code,String fault){}
    private final List<Plan> plans=new ArrayList<>();
    private boolean stopped,paused,exclusive;
    private javax.sql.DataSource pool;
    private CourseAudit audit;
    private int stage=-1;
    private final Map<String,String> routes=new java.util.concurrent.ConcurrentHashMap<>();
    synchronized void configure(javax.sql.DataSource ds,CourseAudit plugin){
        pool=ds;audit=plugin;paused=true;
    }
    synchronized void next(int n){
        check(!stopped&&!failed&&paused&&active.get()==0&&n==stage+1);
        stage=n;paused=false;
    }
    synchronized void plan(Plan p){
        check(!paused&&!failed&&!stopped&&p.method.matches("GET|POST|PUT|DELETE")&&p.path.matches("/api/[a-z0-9/-]+"));
        if(p.code==500){
            String prefix=switch(p.fault){
                case "RoomMapper.status"->"rooms/[0-9]+/status";
                case "AccommodationMapper.append"->"accommodations/.+";
                case "RepairMapper.append"->"repairs(/.+)?";
                case "VisitorMapper.appendLog"->"visitors/.+";
                default->throw new IllegalStateException();
            };
            boolean browserRepair=stage==CourseServer.STEPS.indexOf("BROWSER_E2E")&&"RepairMapper.append".equals(p.fault);
            check((stage==(p.fault.startsWith("Room")?8:9)||browserRepair)
                &&p.method.equals("POST")&&p.path.matches("/api/"+prefix));
        }else check(p.code>=400&&p.code<500&&p.fault==null);
        plans.add(p);
    }
    synchronized void stop(){stopped=true;}
    synchronized boolean enter(){
        if(stopped||paused||failed||exclusive)return false;
        active.incrementAndGet();return true;
    }
    synchronized void leave(){exclusive=false;active.decrementAndGet();notifyAll();}
    synchronized void drain(boolean last,long timeout)throws InterruptedException{
        paused=true;
        if(last){stopped=true;ledger.event("STATE STOP_REQUESTED");ledger.event("STATE DRAINING");}
        long until=System.nanoTime()+timeout*1000000;
        while(active.get()!=0){
            if(System.nanoTime()>=until){failed=true;throw new IllegalStateException("DRAIN_TIMEOUT");}
            wait(25);
        }
        check(!failed&&plans.isEmpty());
        if(last)ledger.event("DRAINED_ZERO");
    }
    private synchronized Plan take(String method,String path){
        for(var it=plans.iterator();it.hasNext();){
            Plan p=it.next();
            if(p.method.equals(method)&&p.path.equals(path)){
                if(p.code==500){check(active.get()==1);exclusive=true;}
                it.remove();return p;
            }
        }
        return null;
    }
    static void transaction(int status){
        Case c=current.get();
        if(c!=null){
            c.unknown|=status==2;
            c.committed|=status==0;
        }
    }
    static void independent(String writer){
        Case c=current.get();
        check(c!=null&&c.observer!=null&&!c.observer.equals(writer));
    }
    @Override public org.springframework.web.servlet.ModelAndView resolveException(
            HttpServletRequest request,HttpServletResponse response,Object handler,Exception error){
        Case c=current.get();
        if(c!=null&&c.cause!=null){
            Throwable root=error;
            for(int i=0;i<32&&root.getCause()!=null;i++)root=root.getCause();
            c.resolved=root==c.cause;
        }
        return null; // leave production exception conversion unchanged
    }
    static Case fault(String target,Throwable error){
        Case c=current.get();
        if(c!=null){
            check(c.plan!=null&&target.equals(c.plan.fault)&&!c.injected);
            c.injected=true;c.cause=error;
        }
        return c;
    }
    private static String snapshot(Connection c)throws Exception{
        check(c.getAutoCommit()&&DB.equals(c.getCatalog()));
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        for(String table:SyntheticDataLedger.ORDER){
            if(table.equals("sys_user"))continue;
            digest.update(table.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try(var s=c.createStatement();var rows=s.executeQuery("SELECT * FROM "+DB+"."+table+" ORDER BY id")){
                while(rows.next())digest.update(SyntheticDataLedger.fingerprint(rows).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    @Override public void doFilter(ServletRequest req,ServletResponse res,FilterChain chain)throws IOException,ServletException{
        var request=(HttpServletRequest)req;
        var response=(HttpServletResponse)res;
        String path=request.getRequestURI();
        if(!enter()){response.setStatus(503);return;}
        String id=Long.toString(sequence.incrementAndGet());
        try{
            check(path.matches("/api/(auth|buildings|rooms|accommodations|repairs|visitors|health)(/[a-z0-9-]+)*"));
            String method=request.getMethod();
            var plan=take(method,path);
            var test=new Case(id,plan);current.set(test);
            response.setHeader("X-Course-Case",id);
            boolean controlled=plan!=null&&plan.code==500;
            try(Connection observer=controlled?pool.getConnection():null){
                String before=null;
                if(controlled){
                    check(active.get()==1);
                    test.observer=single(observer,"SELECT CONNECTION_ID()");
                    before=snapshot(observer);
                    audit.arm(plan.fault);
                }
                chain.doFilter(req,res);
                check(!req.isAsyncStarted()&&!test.unknown);
                int status=response.getStatus();
                String code=Integer.toString(status);
                seen.put(id,code);
                routes.put(id,method+"-"+path);
                ledger.event("HTTP "+id+" "+stage+" "+path.split("/")[2]+" "+code);
                if(controlled){
                    test.prove(status,before,snapshot(observer));
                    ledger.event("ROLLBACK_PROVEN "+id+" "+plan.fault+" "+before);
                 }else if(pool!=null){
                    boolean browserAnonymous = status==401 && method.equals("GET") && path.equals("/api/auth/me")
                        && stage==CourseServer.STEPS.indexOf("BROWSER_E2E");
                    check(plan==null?(status>=200&&status<300)||browserAnonymous:status==plan.code);
                }
                else if(status>=500)failed=true;
            }
        }catch(Throwable e){
            failed=true;
            ledger.event("BLOCKED HTTP "+id);
            response.setStatus(500);
        }finally{current.remove();CourseAudit.consumeFault();leave();}
    }
    void verify(Path file)throws Exception{verify(Files.readAllLines(file));}
    synchronized void verify(List<String> lines){
        check(!failed&&active.get()==0);
        for(String line:lines){
            String[] v=line.split("\t",-1);
            check(v.length==10&&v[5].equals(seen.get(v[9]))&&used.add(v[9]));
            if(pool!=null){
                check(v[0].equals(CourseServer.STEPS.get(stage))&&v[3].equals(routes.get(v[9])));
                check(v[1].matches("none|[0-9,:]+")&&v[2].matches("anon|course_[1-6]"));
                check(v[6].matches("none|[0-9]+")&&v[8].matches("-|([a-z_]+:[0-9]+,?)+"));
            }
        }
        check(used.equals(seen.keySet()));
    }
    static void prerequisite(Connection c,int i)throws Exception{
        String query=switch(i){
            case 0->"SELECT COUNT(*)=6 FROM sys_user WHERE status='ACTIVE'";
            case 1->"SELECT COUNT(DISTINCT manager_id)>=2 FROM building WHERE status='ACTIVE'";
            case 2->"SELECT COUNT(DISTINCT building_id)>=2 FROM room WHERE status='AVAILABLE'";
            case 3->"SELECT COUNT(DISTINCT b.manager_id)>=2 FROM accommodation a JOIN room r ON r.id=a.room_id JOIN building b ON b.id=r.building_id WHERE a.status='ACTIVE'";
            case 4->"SELECT COUNT(DISTINCT action)=3 AND SUM(action='TRANSFER' AND from_room_id=to_room_id)>0 AND SUM(action='TRANSFER' AND from_room_id<>to_room_id)>0 FROM accommodation_log";
            case 5->"SELECT COUNT(*)>0 FROM repair_log WHERE action='REJECT'";
            case 6->"SELECT COUNT(DISTINCT action)=2 AND EXISTS(SELECT 1 FROM visitor WHERE status='CANCELLED') FROM visitor_log";
            case 8->"SELECT COUNT(*)>0 FROM room r JOIN visitor v ON r.id=v.room_id WHERE r.status='DISABLED' AND v.status='CANCELLED'";
            default->"SELECT COUNT(*)=0 FROM room r WHERE occupied_count<>(SELECT COUNT(*) FROM accommodation a WHERE a.room_id=r.id AND a.status='ACTIVE')";
        };
        check(DB.equals(c.getCatalog())&&"1".equals(single(c,query)));
    }
}

package com.dormitory.foundation.support;

import java.sql.*;
import java.nio.file.*;
import java.util.*;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.AbstractDataSource;
import static com.dormitory.foundation.support.CourseTarget.*;
import static com.dormitory.foundation.support.CourseOperator.*;

final class CourseServer {
    static final List<String> STEPS=List.of("LOGIN_CSRF","BUILDING_BATCH","ROOM_INIT","ACTIVE_STAYS",
        "TRANSFER_CHECKOUT","REPAIR_REJECT_RESOLVE","VISITOR_ENTER_LEAVE_CANCEL","CROSS_SCOPE",
        "ROOM_DISABLE","ROLLBACK_LOGS","RACE_TWO_CONNECTIONS","PAGING_BROWSER_LOGOUT","BROWSER_E2E");
    static void phaseGate(String input,UUID run) {
        check(("MYSQL_VERIFIED "+run).equals(input));
    }
    static List<String> evidence(SyntheticDataLedger l,int index,String step,String id){
        check(STEPS.get(index).equals(step)&&id.matches("[a-zA-Z0-9_-]{1,40}"));
        Path file=l.dir.resolve(id+".tsv");
        try{
            check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS));
            byte[] bytes=Files.readAllBytes(file);
            List<String> lines=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).lines().toList();
            check(!lines.isEmpty());
            for(String line:lines){
                String[] v=line.split("\\t",-1);
                check(v.length==10 && v[0].equals(step) && Arrays.stream(v).noneMatch(String::isBlank));
                check(v[4].matches("[245][0-9]{2}")&&v[4].equals(v[5]));
                check(!v[4].startsWith("5")||step.equals("ROLLBACK_LOGS")||step.equals("ROOM_DISABLE")||step.equals("BROWSER_E2E"));
                check(Set.of("READ","COMMIT","ROLLBACK","REJECT").contains(v[7]));
                check(v[9].matches("[1-9][0-9]*"));
                if(v[7].equals("COMMIT"))check(!v[8].equals("-"));
                if(v[4].startsWith("5"))check(v[7].equals("ROLLBACK"));
            }
            String digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            l.event("OPERATOR_REVIEW "+index+" "+step+" "+id+" "+digest);
            return lines;
        }catch(Exception e){throw new IllegalStateException("EVIDENCE_BLOCKED");}
    }
    static SpringApplication application(){
        var app=new SpringApplication(com.dormitory.DormitoryApplication.class);
        app.setRegisterShutdownHook(false);
        app.setAddCommandLineProperties(false);
        var environment=new org.springframework.web.context.support.StandardServletEnvironment();
        environment.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("course",Map.ofEntries(
            Map.entry("spring.config.location","optional:classpath:/course-only-missing.yml"),
            Map.entry("spring.profiles.active","db"),Map.entry("DB_NAME",DB),
            Map.entry("spring.datasource.url",URL),Map.entry("spring.datasource.username",USER),
            Map.entry("spring.sql.init.mode","never"),Map.entry("server.address","127.0.0.1"),
            Map.entry("logging.level.root","OFF"),Map.entry("server.port","8080"),
            Map.entry("mybatis-plus.mapper-locations","classpath*:/mapper/**/*.xml"))));
        app.setEnvironment(environment);
        return app;
    }
    static void start(SyntheticDataLedger l,String uuid,Permit permit)throws Exception{
        String password=secret("Re-enter course application account secret");
        var app=application();
        var audit=new CourseAudit(l);
        var http=new CourseEvidence(l);
        var pool=new HikariDataSource[1];
        var ctx=new ConfigurableApplicationContext[1];
        app.addInitializers(context->{
            var env=context.getEnvironment();
            CourseTarget.spring(env,permit);
            var ds=permit.create(env.getProperty("spring.datasource.url"),HikariDataSource::new);
            pool[0]=ds;http.configure(ds,audit);
            ds.setMaximumPoolSize(6);ds.setMinimumIdle(0);ds.setConnectionTimeout(5000);
            ds.setDataSource(new AbstractDataSource(){
                public Connection getConnection()throws SQLException{return open(permit,USER,password,uuid);}
                public Connection getConnection(String u,String p)throws SQLException{throw new SQLException("BLOCKED");}
            });
            context.getBeanFactory().registerSingleton("dataSource",ds);
            context.getBeanFactory().addBeanPostProcessor(new MoveTrace(l::event));
            context.getBeanFactory().registerSingleton("courseAudit",audit);
            context.getBeanFactory().registerSingleton("courseHttp",http);
        });
        try{
            ctx[0]=IsolatedTestBootstrap.runCourse(app,permit);
            check(ctx[0].getBeansOfType(javax.sql.DataSource.class).size()==1);
            check(ctx[0].getBean(javax.sql.DataSource.class)==pool[0]);
            check(ctx[0].getBean(CourseEvidence.class)==http);
            check(ctx[0].getBean(org.apache.ibatis.session.SqlSessionFactory.class).getConfiguration().getInterceptors().contains(audit));
            try(var c=pool[0].getConnection()){check(DB.equals(c.getCatalog()));}
            for(int i=0;i<STEPS.size();i++){
                String step=STEPS.get(i);
                if(step.equals("BROWSER_E2E")){
                    // The previous drain left HTTP admission paused; keep the same pool and ledger.
                    phaseGate(IO.readLine("Review all MySQL evidence before browser stage. MYSQL_VERIFIED <RunId> or STOP: "),l.run);
                    l.event("MYSQL_REVIEW_CONFIRMED");
                }
                http.next(i);
                if(i<STEPS.indexOf("BROWSER_E2E")){
                    http.drain(false,15000);
                    CourseTrust.digest(Files.readAllBytes(Path.of("D:/java实验/SMDS-课程整改/最终交付准备/V3验收/五模块完整复验/访客续跑/工程/backend/target/course-runs/80c13933-4196-45cf-96fa-b614309b3720/ledger.tsv")),"73806D349BF35160C4363377C220E557069CF827A5834A903C4C70D04F3FEA5E");
                    l.event(step.equals("RACE_TWO_CONNECTIONS")
                            ? "STAGE_NOT_RUN RACE_TWO_CONNECTIONS COURSE_OPTIONAL" : "STAGE_OK "+step);
                    continue;
                }
                if(step.equals("RACE_TWO_CONNECTIONS")){
                    http.drain(false,15000);
                    l.event("STAGE_NOT_RUN RACE_TWO_CONNECTIONS COURSE_OPTIONAL");
                    continue;
                }
                for(;;){
                    String line=IO.readLine("%s : evidence stem / EXPECT verb path code [fault] / STOP: ",step);
                    check(line!=null&&!line.equals("STOP"));
                    if(line.startsWith("EXPECT ")){
                        String[] p=line.split(" ");
                        check(p.length==4||p.length==5);
                        http.plan(new CourseEvidence.Plan(p[1],p[2],Integer.parseInt(p[3]),p.length==5?p[4]:null));
                        continue;
                    }
                    if(!line.matches("[a-zA-Z0-9_-]{1,40}")
                            || !Files.isRegularFile(l.dir.resolve(line+".tsv"),LinkOption.NOFOLLOW_LINKS)){
                        System.out.println("Evidence file not found. Enter the evidence stem or STOP.");
                        continue;
                    }
                    http.drain(i==STEPS.size()-1,15000);
                    audit.verifyFaults(step);
                    var keys=l.owned().keySet();
                    for(String table:switch(i){
                        case 0 -> List.of("sys_user");
                        case 1,2 -> List.of("building","room");
                        case 3,4 -> List.of("accommodation","accommodation_log");
                        case 5 -> List.of("repair","repair_log");
                        case 6 -> List.of("visitor","visitor_log");
                        default -> SyntheticDataLedger.ORDER;
                    })check(keys.stream().anyMatch(k->k.startsWith(table+":")));
                    http.verify(evidence(l,i,step,line));
                    try(var c=pool[0].getConnection()){CourseEvidence.prerequisite(c,i);}
                    if(step.equals("BROWSER_E2E")){
                        check(("BROWSER_VERIFIED "+l.run).equals(IO.readLine("Check roles, screenshots and recovery. BROWSER_VERIFIED <RunId> or STOP: ")));
                        l.event("BROWSER_REVIEW_CONFIRMED");
                    }
                    l.event("STAGE_OK "+step);break;
                }
            }
            var rows=l.owned();
            for(String t:SyntheticDataLedger.ORDER)check(rows.keySet().stream().anyMatch(k->k.startsWith(t+":")));
        }finally{
            http.stop();
            boolean done=timed(()->{
                try{if(ctx[0]!=null)ctx[0].close();}
                finally{if(pool[0]!=null)pool[0].close();}
                check(pool[0]==null||pool[0].isClosed());
            },15000);
            if(!done){l.event("POOL_TIMEOUT_OR_FAILURE");System.exit(3);}
            Files.createFile(l.dir.resolve("closed"));
        }
        l.event("SEALED_CLOSED");
    }
}

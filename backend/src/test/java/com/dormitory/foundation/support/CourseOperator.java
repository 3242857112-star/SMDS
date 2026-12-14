package com.dormitory.foundation.support;

import java.io.Console;
import static com.dormitory.foundation.support.CourseFlow.State.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static com.dormitory.foundation.support.CourseTarget.*;
import static com.dormitory.foundation.support.SyntheticDataLedger.ORDER;

/** Console-only test operator. Never loaded by application component scanning. */
public final class CourseOperator {
    static final String ACCOUNT="'"+USER+"'@'127.0.0.1'";
    static final String SCHEMA="5EA836324B639618677BECD40E8E944E123FE3AF91CB065C6998F9245DEDC929";
    static final Console IO=System.console();
    static boolean validCoursePassword(String value) {
        return value != null && value.matches("[A-Za-z0-9_!@#-]{6,64}");
    }

    static boolean validSyntheticPassword(String value, String admin, String app) {
        return validCoursePassword(value) && !value.equals(admin) && !value.equals(app);
    }

    static String secret(String purpose){
        char[] raw=IO.readPassword("%s: ",purpose);
        check(raw!=null);
        try{check(raw.length>0);return new String(raw);}finally{Arrays.fill(raw,'\0');}
    }
    static String single(Connection c,String q)throws SQLException{
        try(var s=c.createStatement();var r=s.executeQuery(q)){
            check(r.next());String v=r.getString(1);check(!r.next());return v;
        }
    }
    static void exec(Connection c,String q)throws SQLException{
        try(var s=c.createStatement()){s.executeUpdate(q);}
    }
    private static CourseTrust trust;
    static void privileges(Set<String> actual){
        check(actual.containsAll(Set.of("PROCESS","CREATE","CREATE USER","REFERENCES","SELECT","INSERT","UPDATE","DELETE","GRANT:SELECT","GRANT:INSERT","GRANT:UPDATE")));
    }
    static void adminCheck(Connection c)throws SQLException{
        check(trust.admin().equals(single(c,"SELECT CURRENT_USER()")));
        check("NONE".equals(single(c,"SELECT CURRENT_ROLE()"))&&"0".equals(single(c,"SELECT @@global.general_log")));
        var rights=new HashSet<String>();
        try(var st=c.createStatement();var r=st.executeQuery("SELECT privilege_type,is_grantable FROM information_schema.user_privileges WHERE REPLACE(grantee,CHAR(39),'')=CURRENT_USER()")){
            while(r.next()){
                rights.add(r.getString(1));
                if("YES".equals(r.getString(2)))rights.add("GRANT:"+r.getString(1));
            }
        }
        privileges(rights);
    }
    static Connection open(Permit p,String name,String password,String uuid)throws SQLException{
        check(trust!=null);
        CourseTrust.runtime(System.getenv().keySet(),java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
        CourseTrust.uuid(trust.server(),uuid);
        // Reparse the immutable permit. Boot may now own system properties such as spring.beaninfo.ignore.
        // No configuration is rebound here; the driver receives exactly the admitted URL and two credentials.
        var keys=new HashSet<>(System.getenv().keySet());
        var properties=System.getProperties().stringPropertyNames();
        for(String k:properties){
            if(!p.admin&&k.equals("spring.beaninfo.ignore")&&"true".equals(System.getProperty(k)))continue;
            keys.add(k);
        }
        check(TestDatabaseGuard.course(APPROVAL,p.url,p.admin,keys).url.equals(p.url));
        check(p.admin?!name.equals(USER):name.equals(USER));
        var props=new Properties();props.setProperty("user",name);props.setProperty("password",password);
        Connection c;
        try{c=new com.mysql.cj.jdbc.Driver().connect(p.url,props);}
        catch(Exception ignored){throw new SQLException("COURSE_CONNECTION_BLOCKED");}
        finally{props.clear();}
        try{
            try(var s=c.createStatement();var r=s.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")){
                check(r.next()&&!r.getString(2).isBlank());
            }
            check("8.0.45".equals(single(c,"SELECT VERSION()"))&&"3306".equals(single(c,"SELECT @@port")));
            check("".equals(single(c,"SELECT @@mandatory_roles")));
            trust.verifyServer(c);
            if(p.admin){
                check(single(c,"SELECT DATABASE()")==null);
                adminCheck(c);
            }
            else{
                check(DB.equals(single(c,"SELECT DATABASE()")) && (USER+"@127.0.0.1").equals(single(c,"SELECT CURRENT_USER()")));
                check("NONE".equals(single(c,"SELECT CURRENT_ROLE()")));
                grants(c,"");
            }
            return c;
        }catch(Exception e){c.close();throw new SQLException("COURSE_IDENTITY_BLOCKED");}
    }
    static String rights(String t){
        check(ORDER.contains(t));
        return t.equals("sys_user")?"SELECT":t.endsWith("_log")?"SELECT, INSERT":"SELECT, INSERT, UPDATE";
    }
    static void grants(Connection c,String suffix)throws SQLException{
        var expected=new HashSet<String>();
        String who=" TO "+USER+"@127.0.0.1";
        expected.add("GRANT USAGE ON *.*"+who);
        for(String t:ORDER)expected.add("GRANT "+rights(t)+" ON "+DB+"."+t+who);
        try(var s=c.createStatement();var r=s.executeQuery("SHOW GRANTS"+suffix)){
            while(r.next())check(expected.remove(r.getString(1).replace("`","").replace("'","")));
        }
        check(expected.isEmpty());
    }
    static void use(Connection c)throws SQLException{
        c.setCatalog(DB);
        check(DB.equals(c.getCatalog()));
        check(DB.equals(single(c,"SELECT DATABASE()"))&&"utf8mb4".equals(single(c,"SELECT @@character_set_database"))&&"utf8mb4_0900_ai_ci".equals(single(c,"SELECT @@collation_database")));
    }
    static String[] schema()throws Exception{
        byte[] bytes=Files.readAllBytes(Path.of("sql/schema.sql"));
        check(SCHEMA.equalsIgnoreCase(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))));
        String[] ddl=Arrays.stream(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)
            .replaceAll("(?m)^--.*$","").split(";")).map(String::strip).filter(v->!v.isEmpty()).toArray(String[]::new);
        check(ddl.length==9);return ddl;
    }
    static void receipt(Connection c,UUID run)throws SQLException{
        trust.verifyServer(c);
        trust.verifyReceipt(c,run);
    }
    static void account(Connection c)throws SQLException{
        check("1".equals(single(c,"SELECT COUNT(*) FROM mysql.user WHERE user='"+USER+"'")));
        check("Y:ANY".equals(single(c,"SELECT CONCAT(account_locked,':',ssl_type) FROM mysql.user WHERE user='"+USER+"' AND host='127.0.0.1'")));
        grants(c," FOR "+ACCOUNT);
    }
    static void provision(Connection c,SyntheticDataLedger l,String[] ddl,String pass,List<String> hashes)throws Exception{
        check("0".equals(single(c,"SELECT @@global.general_log")));
        check("0".equals(single(c,"SELECT COUNT(*) FROM information_schema.schemata WHERE LOWER(schema_name)='"+DB+"'")));
        check("0".equals(single(c,"SELECT COUNT(*) FROM mysql.user WHERE user='"+USER+"'")));
        exec(c,"CREATE DATABASE "+DB+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        use(c);
        for(String sql:ddl){check(DB.equals(single(c,"SELECT DATABASE()")));exec(c,sql);}
        for(String table:ORDER)check("0".equals(single(c,"SELECT COUNT(*) FROM "+DB+"."+table)));
        check("9".equals(single(c,"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='"+DB+"' AND engine='InnoDB' AND table_collation='utf8mb4_0900_ai_ci'")));
        check("22".equals(single(c,"SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema='"+DB+"'")));
        check(validCoursePassword(pass));
        exec(c,"CREATE USER "+ACCOUNT+" IDENTIFIED BY '"+pass+"' REQUIRE SSL ACCOUNT LOCK ATTRIBUTE '{\"courseRun\":\""+l.run+"\"}'");
        l.event("CREATED_LOCKED");
        receipt(c,l.run);
        for(String t:ORDER)exec(c,"GRANT "+rights(t)+" ON "+DB+"."+t+" TO "+ACCOUNT);
        account(c);
        var entries=new ArrayList<SyntheticDataLedger.Entry>();
        c.setAutoCommit(false);
        try(var ps=c.prepareStatement("INSERT INTO "+DB+".sys_user(id,username,password_hash,name,identity_no,role) VALUES (?,?,?,?,?,?)")){
            for(int i=1;i<=6;i++){
                ps.setLong(1,61000+i);ps.setString(2,"course_"+i);ps.setString(3,hashes.get(i-1));
                ps.setString(4,"合成"+i);ps.setString(5,"COURSE26_"+i);ps.setString(6,i==1?"ADMIN":i<=3?"DORM_MANAGER":"STUDENT");
                check(ps.executeUpdate()==1);
                entries.add(l.capture(c,"sys_user",61000+i,"seed"));
            }
            check("6".equals(single(c,"SELECT COUNT(*) FROM "+DB+".sys_user WHERE status='ACTIVE' AND username=CONCAT('course_',id-61000) AND identity_no=CONCAT('COURSE26_',id-61000) AND role=CASE WHEN id=61001 THEN 'ADMIN' WHEN id<61004 THEN 'DORM_MANAGER' ELSE 'STUDENT' END")));
            try{c.commit();}catch(Exception e){l.event("UNKNOWN SEED");throw e;}
        }catch(Exception e){c.rollback();throw e;}
        c.setAutoCommit(true);
        entries.forEach(v->l.settle(v,true));
    }
    static void lock(Connection c,UUID run)throws Exception{
        receipt(c,run);
        exec(c,"ALTER USER "+ACCOUNT+" ACCOUNT LOCK");
        receipt(c,run);
        account(c);
        check("0".equals(single(c,"SELECT COUNT(*) FROM information_schema.processlist WHERE user='"+USER+"'")));
        System.out.println("LOCKED_ZERO_SESSIONS");
    }
    static boolean timed(Runnable stop,long millis){
        var task=new FutureTask<>(stop,true);
        var thread=new Thread(task,"course-close");thread.setDaemon(true);thread.start();
        try{return task.get(millis,TimeUnit.MILLISECONDS);}catch(Exception e){task.cancel(true);return false;}
    }
    static void finish(SyntheticDataLedger l,Runnable close,Runnable lock,long ms){
        boolean closed=timed(close,ms);
        try{lock.run();}catch(Exception e){l.event("LOCK_BLOCKED");throw e;}
        l.event(closed?"CLOSED":"CLOSE_BLOCKED");check(closed);
    }

    static void lockFresh(Permit p,String name,String pass,String uuid,UUID run){
        try(var recovery=open(p,name,pass,uuid)){lock(recovery,run);}
        catch(Exception e){throw new IllegalStateException("LOCK_BLOCKED");}
    }
    static List<String> childCommand(UUID id){
        return List.of(Path.of(System.getProperty("java.home"),"bin","java.exe").toString(),
            "-cp",System.getProperty("java.class.path"),CourseOperator.class.getName(),APPROVAL,"app",id.toString());
    }
    static byte[] auditKey(){
        char[] input=IO.readPassword("Independent 32-byte audit key (64 hex, same for child): ");
        check(input!=null);
        try{check(input.length==64);return HexFormat.of().parseHex(input,0,64);}
        finally{Arrays.fill(input,(char)0);}
    }
    static Path historicalEvidencePath() {
        check(IO != null);
        String input = IO.readLine("Absolute path to independently archived course evidence: ");
        check(input != null && !input.isBlank());
        Path path = Path.of(input.trim());
        check(path.isAbsolute() && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS));
        return path;
    }

    static byte[] readHistoricalEvidence(Path path) throws Exception {
        byte[] bytes = Files.readAllBytes(path);
        CourseTrust.digest(bytes, "73806D349BF35160C4363377C220E557069CF827A5834A903C4C70D04F3FEA5E");
        return bytes;
    }

    static void execute(String[] args)throws Exception{
        if(args.length==2&&args[1].equals("offline")){
            local(false,args[0]);local(true,args[0]);schema();
            System.out.println("OFFLINE_POLICY_ONLY");return;
        }
        check(IO!=null&&args.length==3&&APPROVAL.equals(args[0]));
        UUID id=UUID.fromString(args[2]);
        Path root=Path.of("backend/target/course-runs").toAbsolutePath();
        Path dir=root.resolve(id.toString());
        trust=CourseTrust.load(id);
        String uuid=trust.server();

        if(args[1].equals("app")){
            check(ProcessHandle.current().parent().orElseThrow().pid()==Long.parseLong(Files.readString(dir.resolve("admitted"))));
            check(Files.exists(dir.resolve("admitted")));
            Files.createFile(dir.resolve("once"));
            CourseServer.start(new SyntheticDataLedger(dir,auditKey(),true),uuid,local(false,args[0]));
            return;
        }
        boolean recovery=args[1].equals("lock");check(recovery||"run".equals(args[1]));
        Permit admin=local(true,args[0]);
        local(false,args[0]);
        var ddl=recovery?null:schema();
        check(id.toString().equals(IO.readLine("Re-enter approved RunId: ")));
        String name=IO.readLine("Installation administrator: ");
        check(trust.admin().startsWith(name+"@")&&name.matches("[A-Za-z0-9_]{1,32}")&&!name.startsWith("smds_it_"));
        String pass=secret("Installation administrator secret");
        if(recovery){
            lockFresh(admin,name,pass,uuid,id);return;
        }
        Files.createDirectories(root);Files.createDirectory(dir);
        check(dir.toRealPath().equals(dir)&&!Files.isSymbolicLink(root));
        var l=new SyntheticDataLedger(dir,auditKey(),false);
        var flow=new CourseFlow(l);
        flow.move(AUTHORIZED);
        try{
        byte[] saved = readHistoricalEvidence(historicalEvidencePath());
        var expected=new java.util.TreeMap<String,String>();
        for(String line:new String(saved,java.nio.charset.StandardCharsets.UTF_8).lines().toList()){
            String[] fields=line.split("\t",-1);
            if(fields[4].startsWith("OWN ")){
                String[] value=fields[4].split(" ");
                check(value.length==4 && value[1].matches("[a-z_]+:[1-9][0-9]*")
                        && value[2].matches("[a-f0-9]{64}") && expected.put(value[1],value[2])==null);
            }
        }
        check(expected.size()==43);
        flow.move(INITIALIZING);
        try(var c=open(admin,name,pass,uuid)){
            receipt(c,id);
            account(c);
            check("0".equals(single(c,"SELECT COUNT(*) FROM information_schema.processlist WHERE user='"+USER+"'")));
            check("1".equals(single(c,"SELECT GET_LOCK('smds_test_member5_full_it.provision',0)")));
            use(c);
            c.setAutoCommit(false);
            var store=SyntheticDataLedger.jdbc(c);
            var actual=new java.util.TreeMap<String,String>();
            for(String table:ORDER) actual.putAll(store.scan(table));
            check(actual.equals(expected));
            for(var record:expected.entrySet()){
                var parts=record.getKey().split(":");
                var entry=l.capture(c,parts[0],Long.parseLong(parts[1]),"RecoveredCommitted");
                check(record.getValue().equals(entry.fingerprint()));
                l.settle(entry,true);
            }
            c.rollback();
            l.event("RECOVERED_COMMITTED_ROWS 73806D349BF35160C4363377C220E557069CF827A5834A903C4C70D04F3FEA5E");
        }
        flow.move(READY);
        Process[] child=new Process[1];
        Thread hook=new Thread(()->{
            try{lockFresh(admin,name,pass,uuid,id);}
            catch(Throwable e){System.err.println("LOCK_BLOCKED");}
        });
        Runtime.getRuntime().addShutdownHook(hook);
        try{
            try(var c=open(admin,name,pass,uuid)){
                receipt(c,id);account(c);
                exec(c,"ALTER USER "+ACCOUNT+" ACCOUNT UNLOCK");
            }
            Files.writeString(dir.resolve("admitted"),Long.toString(ProcessHandle.current().pid()),StandardOpenOption.CREATE_NEW);
            flow.move(RUNNING);l.event("HANDOFF");
            var pb=new ProcessBuilder(childCommand(id));
            pb.environment().keySet().removeIf(k->!CourseTrust.ENV.contains(k.toUpperCase(Locale.ROOT)));
            child[0]=pb.inheritIO().start();
            check(child[0].waitFor(3,TimeUnit.HOURS)&&child[0].exitValue()==0&&Files.isRegularFile(dir.resolve("closed")));
            l.resume("SEALED_CLOSED");
        }finally{
            try{
                if(child[0]!=null&&child[0].isAlive()){
                    child[0].destroyForcibly();
                    child[0].waitFor(15,TimeUnit.SECONDS);
                }
            }finally{
                try{lockFresh(admin,name,pass,uuid,id);}
                finally{Runtime.getRuntime().removeShutdownHook(hook);}
            }
        }
        // STOP and DRAIN were durably recorded by the child before sealing.
        flow.confirmClosed();
        flow.move(LOCKED);
        l.event("CLEANUP_NOT_AUTHORIZED");
        schema();
        }catch(Throwable failure){
            try{flow.move(failure instanceof IllegalStateException?BLOCKED:UNKNOWN);}catch(Throwable ignored){System.err.println("UNKNOWN - retain evidence");}
            throw failure;
        }
    }
    public static void main(String[] args){
        try{execute(args);System.out.println("COURSE_OPERATION_COMPLETED");}
        catch(Throwable e){System.err.println("BLOCKED: retain evidence; verify lock independently");System.exit(2);}
    }
}

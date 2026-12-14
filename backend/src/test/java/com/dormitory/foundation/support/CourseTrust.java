package com.dormitory.foundation.support;

import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import static com.dormitory.foundation.support.CourseTarget.*;

/** Installed independently by the reviewer. No enrollment or trust-on-first-use path. */
record CourseTrust(UUID run,String server,String admin,String manifest) {
    static final Path ROOT=Path.of("C:/ProgramData/SMDS-Course-Full-E2E");
    static final Set<String> ENV=Set.of("SYSTEMROOT","WINDIR","TEMP","TMP","PATH");
    static void runtime(Collection<String> keys,List<String> options){
        check(options.isEmpty());
        for(String k:keys)check(ENV.contains(k.toUpperCase(Locale.ROOT)));
    }
    static void uuid(String expected,String actual){
        check(expected!=null&&expected.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
            &&!new UUID(0,0).toString().equals(expected)&&expected.equals(actual));
    }
    static void digest(byte[] bytes,String expected)throws Exception{
        check(HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(expected));
    }
    static CourseTrust load(UUID id)throws Exception{
        runtime(System.getenv().keySet(),java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments());
        check(Runtime.version().version().equals(List.of(17,0,21))&&Runtime.version().build().orElse(-1)==9);
        Path file=ROOT.resolve("approval.txt");
        check(!Files.isWritable(ROOT.resolve("baseline.txt"))&&!Files.isWritable(ROOT)&&!Files.isWritable(file)&&file.toRealPath().equals(file));
        var a=Files.readAllLines(file);
        check(a.size()==6&&APPROVAL.equals(a.get(0))&&id.toString().equals(a.get(1))
            &&!id.equals(new UUID(0,0))&&a.get(3).matches("[A-Za-z0-9_]{1,32}@(localhost|127\\.0\\.0\\.1)")
            &&a.get(5).equals("LOG_AND_ACL_REVIEWED"));
        uuid(a.get(2),a.get(2));
        byte[] bytes=Files.readAllBytes(ROOT.resolve("baseline.txt"));
        digest(bytes,a.get(4));
        var lines=new String(bytes,java.nio.charset.StandardCharsets.UTF_8).lines().toList();
        check(lines.size()>5&&lines.get(0).equals(System.getProperty("java.home"))
            &&lines.get(1).equals(System.getProperty("java.class.path"))
            &&lines.get(2).equals(Path.of("").toRealPath().toString()));
        var paths=new HashSet<Path>();
        for(String row:lines.subList(3,lines.size())){
            Path path=Path.of(row.substring(66));
            check(path.isAbsolute()&&path.toRealPath().equals(path)&&paths.add(path));
            digest(Files.readAllBytes(path),row.substring(0,64));
        }
        for(String f:(lines.get(0)+";"+lines.get(1)).split(";")){
            try(var walk=Files.walk(Path.of(f))){
                walk.forEach(p->check(!Files.isSymbolicLink(p)&&(Files.isDirectory(p)||paths.contains(p))));
            }
        }
        return new CourseTrust(id,a.get(2),a.get(3),a.get(4));
    }
    void verifyServer(java.sql.Connection c)throws java.sql.SQLException{
        uuid(server,CourseOperator.single(c,"SELECT @@server_uuid"));
    }
    void verifyReceipt(java.sql.Connection c,UUID expected)throws java.sql.SQLException{
        check(run.equals(expected));
        try(var st=c.createStatement();var r=st.executeQuery("SELECT USER,HOST,ATTRIBUTE->>'$.courseRun' FROM information_schema.USER_ATTRIBUTES WHERE USER='"+USER+"'")){
            check(r.next());account(r.getString(1),r.getString(2),r.getString(3));check(!r.next());
        }
    }
    void account(String user,String host,String marker){
        check(USER.equals(user)&&"127.0.0.1".equals(host)&&run.toString().equals(marker));
    }
}

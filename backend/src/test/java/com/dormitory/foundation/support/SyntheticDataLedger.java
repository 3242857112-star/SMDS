package com.dormitory.foundation.support;

import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import static com.dormitory.foundation.support.CourseTarget.*;

final class SyntheticDataLedger {
    static final List<String> ORDER=List.of("visitor_log","repair_log","accommodation_log",
        "visitor","repair","accommodation","room","building","sys_user");
    static final Map<String,String> KEYS=Map.of(
        "sys_user","username,identity_no,role","building","code,manager_id",
        "room","building_id,room_no","accommodation","student_id,room_id,bed_no,check_in_at",
        "repair","student_id,room_id,submitted_at","visitor","student_id,room_id,registered_by,expected_at",
        "visitor_log","visitor_id,operator_id,action","repair_log","repair_id,operator_id,action",
        "accommodation_log","accommodation_id,source_accommodation_id,student_id,operator_id,action");
    final Path dir;
    final UUID run;
    private final javax.crypto.Mac mac;
    private final Path file;
    private String head="ROOT";
    private int count;
    private boolean broken;
    SyntheticDataLedger(Path dir){this(dir,new java.security.SecureRandom().generateSeed(32),false);}
    SyntheticDataLedger(Path dir,byte[] key,boolean child){
        this.dir=dir;run=UUID.fromString(dir.getFileName().toString());
        file=dir.resolve("ledger.tsv");
        try{
            check(dir.toRealPath().equals(dir.toAbsolutePath())&&key.length==32);
            mac=javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(key,"HmacSHA256"));
            if(child)resume("HANDOFF");else Files.createFile(file);
        }catch(Exception e){throw new IllegalStateException("LEDGER_BLOCKED");}
        finally{Arrays.fill(key,(byte)0);}
    }
    private String sign(String s){
        return HexFormat.of().formatHex(mac.doFinal(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    private List<String> verify(String end)throws Exception{
        check(!broken&&Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS));
        String text=Files.readString(file);
        check(text.isEmpty()||text.endsWith("\n"));
        String prev="ROOT";int n=0;
        var records=new ArrayList<String>();
        for(String line:text.lines().toList()){
            String[] a=line.split("\t",-1);
            check(a.length==6&&a[0].equals(run.toString())&&a[1].equals(""+(++n))&&prev.equals(a[3]));
            check(sign(line.substring(0,line.lastIndexOf('\t'))).equals(a[5]));
            prev=a[5];if(n==count)check(head.equals(prev));
            records.add(a[4]);
        }
        if(end==null)check(n==count&&prev.equals(head));
        else{
            check(n>count&&records.get(n-1).equals(end));
            head=prev;count=n;
        }
        return records;
    }
    synchronized void requireClosed()throws Exception{
        var lines=verify(null);
        int stop=lines.indexOf("STATE STOP_REQUESTED"),drain=lines.indexOf("STATE DRAINING");
        check(stop>=0&&drain>stop&&lines.indexOf("DRAINED_ZERO")>drain&&lines.get(lines.size()-1).equals("SEALED_CLOSED"));
        owned();
    }
    synchronized void resume(String end)throws Exception{verify(end);}
    synchronized void event(String line){
        try{
            check(line.matches("[A-Za-z0-9_.:/=, +|-]+"));
            verify(null);
            String payload=run+"\t"+(count+1)+"\t"+java.time.Instant.now()+"\t"+head+"\t"+line;
            String next=sign(payload);
            Files.writeString(file,payload+"\t"+next+"\n",StandardOpenOption.APPEND,StandardOpenOption.SYNC,LinkOption.NOFOLLOW_LINKS);
            head=next;count++;
        }catch(Exception e){broken=true;throw new IllegalStateException("LEDGER_BLOCKED");}
    }
    record Entry(String table,long id,String fingerprint,String source) {
        Entry {check(KEYS.containsKey(table)&&id>0&&fingerprint.matches("[a-f0-9]{64}")&&source.matches("[A-Za-z0-9_.-]+"));}
        String key(){return table+":"+id;}
    }
    static String fingerprint(ResultSet r) throws Exception{
        var digest=MessageDigest.getInstance("SHA-256");
        for(int i=1;i<=r.getMetaData().getColumnCount();i++){
            String value=r.getString(i);
            digest.update((value==null?"-1:":value.length()+":"+value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    private static Map<String,String> read(Connection c,String t,Long id)throws Exception{
        check(KEYS.containsKey(t));
        Map<String,String> rows=new TreeMap<>();
        String sql="SELECT id,created_at,"+KEYS.get(t)+" FROM "+DB+"."+t+
            (id==null?" ORDER BY id FOR UPDATE":" WHERE id=?");
        try(var s=c.prepareStatement(sql)){
            if(id!=null)s.setLong(1,id);
            try(var rs=s.executeQuery()){
                while(rs.next())rows.put(t+":"+rs.getLong(1),fingerprint(rs));
            }
        }
        return rows;
    }
    Entry capture(Connection c,String t,long id,String source)throws Exception{
        var row=new Entry(t,id,Objects.requireNonNull(read(c,t,id).get(t+":"+id)),source+"."+CourseEvidence.caseId());
        event("PENDING "+row.key()+" "+row.fingerprint()+" "+row.source());
        return row;
    }
    void settle(Entry e,boolean committed){
        event((committed?"OWN ":"UNDO ")+e.key()+" "+e.fingerprint()+" "+e.source());
    }
    synchronized Map<String,String> owned()throws Exception{
        var owned=new TreeMap<String,String>();var pending=new HashMap<String,String>();
        for(String line:verify(null)){
            var x=line.split(" ");
            check(!line.contains("UNKNOWN")&&!line.contains("BLOCKED"));
            if(Set.of("PENDING","OWN","UNDO").contains(x[0])){
                check(x.length==4&&x[1].matches("[a-z_]+:[1-9][0-9]*")&&KEYS.containsKey(x[1].split(":")[0])
                    &&x[2].matches("[a-f0-9]{64}")&&!owned.containsKey(x[1]));
                String token=x[2]+" "+x[3];
                if(x[0].equals("PENDING"))check(pending.putIfAbsent(x[1],token)==null);
                else{
                    check(token.equals(pending.remove(x[1])));
                    if(x[0].equals("OWN"))owned.put(x[1],x[2]);
                }
            }
        }
        check(pending.isEmpty()&&!owned.isEmpty());
        return owned;
    }
    interface Store {
        void begin()throws Exception;
        Map<String,String> scan(String t)throws Exception;
        int delete(String t,long id)throws Exception;
        void commit()throws Exception;
        void rollback()throws Exception;
    }
    void clean(Store store)throws Exception{
        var expected=owned();
        store.begin();
        try{
            var actual=new TreeMap<String,String>();
            for(String t:ORDER){
                var rows=store.scan(t);
                event("BEFORE "+t+" "+rows.size());actual.putAll(rows);
            }
            check(actual.equals(expected));
            for(String t:ORDER)for(String key:expected.keySet())if(key.startsWith(t+":")){
                long id=Long.parseLong(key.split(":")[1]);
                check(store.delete(t,id)==1);event("DELETE "+key+" 1");
            }
            for(String t:ORDER){
                int count=store.scan(t).size();event("AFTER "+t+" "+count);check(count==0);
            }
            check(expected.equals(owned()));
            try{store.commit();}catch(Exception e){event("UNKNOWN CLEANUP");throw e;}
        }catch(Exception e){
            try{store.rollback();}finally{event("CLEANUP_BLOCKED_VERIFY_OUTCOME");}
            throw e;
        }
        event("CLEANUP_COMMITTED");
    }
    static Store jdbc(Connection c){
        return new Store(){
            public void begin()throws SQLException{
                check(c.getAutoCommit()&&DB.equals(c.getCatalog()));
                c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);c.setAutoCommit(false);
            }
            public Map<String,String> scan(String t)throws Exception{return read(c,t,null);}
            public int delete(String t,long id)throws SQLException{
                check(KEYS.containsKey(t)&&id>0);
                try(var s=c.prepareStatement("DELETE FROM "+DB+"."+t+" WHERE id=?")){
                    s.setLong(1,id);return s.executeUpdate();
                }
            }
            public void commit()throws SQLException{c.commit();}
            public void rollback()throws SQLException{c.rollback();}
        };
    }
}

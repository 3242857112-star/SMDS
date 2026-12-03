import java.sql.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
public class SupplementVerifier extends IsolationVerifier {
 static String probeDb,probeUrl; static final String SOURCE=System.getenv("SMDS_SOURCE_DB");
 static void error(SQLException e){Matcher m=Pattern.compile("(?:Check constraint|CONSTRAINT) ['`]?([a-zA-Z0-9_]+)",Pattern.CASE_INSENSITIVE).matcher(e.getMessage());note("MYSQL_ERROR code="+e.getErrorCode()+" SQLState="+e.getSQLState()+" constraint="+(m.find()?m.group(1):"not_extracted")+"\nFull message: "+e.getMessage());}
 static void exec(Connection c,String sql)throws SQLException{note("```sql\n"+sql+";\n```");try(Statement s=c.createStatement()){note("affected="+s.executeUpdate(sql));}catch(SQLException e){error(e);throw e;}}
 static String snap(Connection c)throws Exception{if(c.getCatalog().equals(db))return snapshot(c);require(c.getCatalog().equals(probeDb),"Isolation guard");return query(c,"SELECT * FROM repair_status_probe ORDER BY id")+query(c,"SELECT * FROM visitor_status_probe ORDER BY id");}
 static void testAt(boolean probe,String name,String expected,Work w)throws Exception{
  note("\n## "+name+"\n目的/预期："+expected);
  try(Connection c=probe?DriverManager.getConnection(probeUrl,databaseUser(),System.getenv("SMDS_TEST_PASSWORD")):open()){
   String before=snap(c);c.setAutoCommit(false);note("START TRANSACTION");Exception problem=null;
   try{w.run(c);}catch(Exception e){problem=e;if(e instanceof SQLException)error((SQLException)e);note("Test exception: "+e.getMessage());}
   finally{try{c.rollback();note("ROLLBACK executed even after test failure");require(before.equals(snap(c)),"Snapshot mismatch after rollback");note("SNAPSHOT_MATCH=true");}catch(Exception e){problem=e;note("ROLLBACK_OR_SNAPSHOT_FAILURE="+e.getMessage());}}
   if(problem==null){passed++;note("结果PASS");System.out.println("PASS "+name);}else{failed++;note("结果FAIL: "+problem.getMessage());System.out.println("FAIL "+name);}
  }save();
 }
 static void expectError(Connection c,String sql,int code,String named)throws Exception{boolean hit=false;try{exec(c,sql);}catch(SQLException e){require(e.getErrorCode()==code,"Unexpected error code");if(named!=null)require(e.getMessage().contains(named),"Wrong named CHECK");hit=true;}require(hit,"Invalid statement was accepted");}
 static void boundary(String name,String sql,int code)throws Exception{testAt(false,"边界 "+name,code==0?"合法值接受且回滚快照相同":"拒绝非法值，错误码"+code+"，保存完整错误并回滚",c->{if(code==0)exec(c,sql);else expectError(c,sql,code,null);});}
 static String clause(Connection c,String name)throws Exception{String sql="SELECT CHECK_CLAUSE FROM information_schema.check_constraints WHERE constraint_schema='"+SOURCE+"' AND constraint_name='"+name+"'";note(sql);try(Statement s=c.createStatement();ResultSet r=s.executeQuery(sql)){require(r.next(),"Original actual CHECK missing");String x=r.getString(1);require(!r.next(),"CHECK not unique");note("ACTUAL_CHECK_DEFINITION_RAW "+name+" = "+x);
String decoded=x.replace("\\'", "'");
String parent=name.equals("ck_repair_status")?"repair":"visitor";
String ddl=query(c,"SHOW CREATE TABLE "+SOURCE+"."+parent);
require(ddl.contains(decoded),"Decoded definition must occur verbatim in original SHOW CREATE TABLE");
note("ACTUAL_CHECK_DEFINITION_VERIFIED "+name+" = "+decoded+"; escaped metadata quotes normalized and cross-checked against SHOW CREATE TABLE");return decoded;}}
 static void parallel()throws Exception{
  note("\n## 同学生跨两个不同房间并发\n预期：两个独立会话，room3/room4争同学生7；A成功，B1062，B先前写入回滚。");ExecutorService pool=Executors.newSingleThreadExecutor(); Connection a=open(), b=open();
  try{
   note("sessionA="+query(a,"SELECT CONNECTION_ID(),DATABASE()")+"sessionB="+query(b,"SELECT CONNECTION_ID(),DATABASE()"));String before=snapshot(a);a.setAutoCommit(false);b.setAutoCommit(false);
   exec(a,acc(300,7,3,1));exec(a,"UPDATE room SET occupied_count=occupied_count+1 WHERE id=3");
   exec(b,"UPDATE room SET room_no='LOSER_TEMP' WHERE id=4");
   CountDownLatch started=new CountDownLatch(1);String bsql=acc(301,7,4,1);note("B_SQL="+bsql);
   Future<SQLException> f=pool.submit(()->{started.countDown();try(Statement s=b.createStatement()){s.executeUpdate(bsql);return null;}catch(SQLException e){return e;}});
   require(started.await(5,TimeUnit.SECONDS),"B not started");Thread.sleep(500);note("B_PENDING_BEFORE_A_COMMIT="+!f.isDone());a.commit();note("A COMMIT");SQLException err=f.get(15,TimeUnit.SECONDS);require(err!=null,"Both succeeded");error(err);require(err.getErrorCode()==1062 && err.getMessage().contains("uk_accommodation_active_student"),"Expected student unique key");
   b.rollback();note("B ROLLBACK");String after=snapshot(a);require(scalar(a,"SELECT COUNT(*) FROM accommodation WHERE student_id=7 AND status='ACTIVE'")==1,"Duplicate student");require(scalar(a,"SELECT COUNT(*) FROM accommodation WHERE id=301")==0,"Loser inserted");require(query(a,"SELECT room_no FROM room WHERE id=4").equals("104|\n"),"Loser earlier update not rolled back");require(scalar(a,"SELECT occupied_count FROM room WHERE id=3")==1,"Winner count");require(scalar(a,"SELECT occupied_count FROM room WHERE id=4")==0,"Loser count");
   note("Before/after九表快照已保存；A提交导致合法变化，不要求全库等于执行前；B的房号修改、住宿和计数分别核对。");passed++;note("结果PASS");System.out.println("PASS cross-room concurrency");
  }catch(Exception e){failed++;note("结果FAIL: "+e.getMessage());}finally{try{a.rollback();note("A final explicit ROLLBACK");}finally{b.rollback();note("B final explicit ROLLBACK");snapshot(a);a.close();b.close();pool.shutdownNow();save();}}
 }
 public static void main(String[] args)throws Exception{
  require(SOURCE!=null && SOURCE.matches("smds_lab_v3_[A-Za-z0-9_]+"),"SMDS_SOURCE_DB must name an isolated first-round database");
  dir=Path.of(args[0]).toAbsolutePath();Files.createDirectories(dir);db="smds_lab_v3r2_"+LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))+"_"+UUID.randomUUID().toString().substring(0,8);probeDb=db+"_checks";String server="jdbc:mysql://127.0.0.1:3306/", opts="?serverTimezone=Asia/Shanghai&connectTimeout=5000&socketTimeout=30000";
  require(db.matches("smds_lab_v3r2_[a-zA-Z0-9_]+"),"Unsafe name");note("# 第二轮隔离补测\nMain="+db+"\nIndependentChecks="+probeDb+"\nOriginal="+SOURCE+" (metadata read only, never modified)\n正式库未选择或修改。第一轮证据不变。");
  try(Connection c=DriverManager.getConnection(server+opts,databaseUser(),System.getenv("SMDS_TEST_PASSWORD"))){require(query(c,"SELECT VERSION()").startsWith("8.0.45"),"Unexpected server");String repair=clause(c,"ck_repair_status"), visitor=clause(c,"ck_visitor_status");exec(c,"CREATE DATABASE "+db+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");exec(c,"CREATE DATABASE "+probeDb+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");probeUrl=server+probeDb+opts;
   try(Connection p=DriverManager.getConnection(probeUrl,databaseUser(),System.getenv("SMDS_TEST_PASSWORD"))){exec(p,"CREATE TABLE repair_status_probe(id BIGINT PRIMARY KEY,status VARCHAR(20) NOT NULL,CONSTRAINT ck_repair_status CHECK("+repair+")) ENGINE=InnoDB");exec(p,"CREATE TABLE visitor_status_probe(id BIGINT PRIMARY KEY,status VARCHAR(16) NOT NULL,CONSTRAINT ck_visitor_status CHECK("+visitor+")) ENGINE=InnoDB");require(scalar(p,"SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND constraint_type='CHECK'")==2,"Not isolated checks");query(p,"SHOW CREATE TABLE repair_status_probe");query(p,"SHOW CREATE TABLE visitor_status_probe");}
  }catch(Exception e){if(e instanceof SQLException)error((SQLException)e);note("SETUP_FAIL="+e.getMessage());save();throw e;}
  url=server+db+opts;try(Connection c=open()){for(String ddl:Files.readString(Path.of(args[1])).split(";\\s*(?:\\r?\\n|$)"))if(!ddl.isBlank())exec(c,ddl);seed(c);}
  String[][] sets={{"repair_status_probe","ck_repair_status","SUBMITTED,PROCESSING,PENDING_CONFIRM,COMPLETED,CANCELLED"},{"visitor_status_probe","ck_visitor_status","REGISTERED,INSIDE,LEFT,CANCELLED"}};
  for(String[] set:sets){for(String status:set[2].split(","))testAt(true,set[1]+"合法 "+status,"仅目标CHECK表接受合法状态",c->exec(c,"INSERT INTO "+set[0]+" VALUES(1,'"+status+"')"));testAt(true,set[1]+"独立非法值","3819且完整消息包含确切目标约束名",c->expectError(c,"INSERT INTO "+set[0]+" VALUES(1,'INVALID')",3819,set[1]));testAt(true,set[1]+" NOT NULL","1048来源于NOT NULL，不冒称CHECK拒绝NULL",c->expectError(c,"INSERT INTO "+set[0]+" VALUES(1,NULL)",1048,null));}
  testAt(false,"原失败根因 repair","重现重叠约束错误并保存实际名称；不计为目标CHECK通过",c->expectError(c,"UPDATE repair SET status='INVALID' WHERE id=1",3819,null));
  testAt(false,"原失败根因 visitor","重现重叠约束错误并保存实际名称；不计为目标CHECK通过",c->expectError(c,"UPDATE visitor SET status='INVALID' WHERE id=1",3819,null));
  testAt(false,"同房换床完整日志","旧新房均2，床1→2，旧TRANSFERRED、新ACTIVE、TRANSFER日志学生房床一致，人数净零",c->{exec(c,"UPDATE accommodation SET status='TRANSFERRED',check_out_at='2026-01-03' WHERE id=2");exec(c,"INSERT INTO accommodation(id,student_id,room_id,bed_no,status,check_in_at,operator_id) VALUES(100,3,2,2,'ACTIVE','2026-01-03',2)");exec(c,"INSERT INTO accommodation_log(id,accommodation_id,source_accommodation_id,student_id,from_room_id,from_bed_no,to_room_id,to_bed_no,action,operator_id,operated_at,reason) VALUES(100,100,2,3,2,1,2,2,'TRANSFER',2,'2026-01-03','Test same room')");require(scalar(c,"SELECT COUNT(*) FROM accommodation_log l JOIN accommodation o ON o.id=l.source_accommodation_id JOIN accommodation n ON n.id=l.accommodation_id WHERE l.id=100 AND o.status='TRANSFERRED' AND n.status='ACTIVE' AND l.student_id=o.student_id AND o.student_id=n.student_id AND l.from_room_id=o.room_id AND l.to_room_id=n.room_id AND l.from_room_id=l.to_room_id AND l.from_bed_no=o.bed_no AND l.to_bed_no=n.bed_no AND l.from_bed_no=1 AND l.to_bed_no=2 AND o.check_out_at=n.check_in_at AND n.check_in_at=l.operated_at")==1,"Transfer snapshot mismatch");require(scalar(c,"SELECT occupied_count FROM room WHERE id=2")==1,"Count changed");require(scalar(c,"SELECT COUNT(*) FROM accommodation WHERE room_id=2 AND status='ACTIVE'")==1,"Count mismatch");});
  for(String line:Files.readAllLines(Path.of(args[2]))){if(line.isBlank()||line.startsWith("#"))continue;String[] p=line.split("\t",3);boundary(p[0],p[2],Integer.parseInt(p[1]));}
  parallel();note("\n尚未测试：实际Service的认证授权、事务传播、状态边拦截和锁协议；没有开发业务代码。所有案例为数据库约束或SQL事务补测。原始库、原执行文件未修改。测试结束停止。");save();System.out.println("MAIN="+db+" CHECKS="+probeDb+" PASS="+passed+" FAIL="+failed);System.out.println("Evidence="+dir);if(failed>0)System.exit(2);
 }
}

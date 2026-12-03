import java.sql.*;import java.nio.file.*;import java.time.*;import java.util.*;import java.util.concurrent.*;
public class ProductionInitializer extends InitializationChecks {
 static final String TARGET="dormitory_management";
 static final String SH="f679050ba93d0cbc8f88d2f309c9cf760c6fdfb05a4540bf18405c9b0ef5570e",DH="e30483ffaad811d8ebd6ccb38764c505188640a01ccfd7793cdae454da85e9e7";
 static boolean ddlStarted=false,ddlVerified=false,committed=false;static String phase="preflight";
 static String hash(Path p)throws Exception{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
 static void files(Path schema,Path data)throws Exception{require(hash(schema).equals(SH),"schema SHA256 mismatch");require(hash(data).equals(DH),"data SHA256 mismatch");note("SHA256 schema="+SH+" data="+DH);}
 static void quiet(Connection c)throws Exception{
  String sql="SELECT ID,DB,COMMAND,STATE FROM information_schema.PROCESSLIST WHERE ID<>CONNECTION_ID() AND COMMAND NOT IN ('Sleep','Daemon')";
  require(query(c,sql).isBlank(),"Other active sessions detected; stop before modifying");
  require(scalar(c,"SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_mysql_thread_id<>CONNECTION_ID()") ==0,"Other open transactions detected; stop");
 }
 static void preflight(Connection c,Path schema,Path data)throws Exception{
  files(schema,data);require(query(c,"SELECT DATABASE()").trim().equals(TARGET+"|"),"Wrong target");require(query(c,"SELECT VERSION()").trim().equals("8.0.45|"),"Wrong server");check(c,"数据库字符集","SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name=DATABASE() AND default_character_set_name='utf8mb4' AND default_collation_name='utf8mb4_0900_ai_ci'",1);
  check(c,"执行前空表视图","SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()",0);check(c,"执行前无触发器","SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema=DATABASE()",0);check(c,"执行前无例程","SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema=DATABASE()",0);check(c,"执行前无事件","SELECT COUNT(*) FROM information_schema.events WHERE event_schema=DATABASE()",0);
  boolean cr=false,in=false,ref=false,process=false;try(Statement s=c.createStatement();ResultSet r=s.executeQuery("SHOW GRANTS FOR CURRENT_USER")){while(r.next()){String g=r.getString(1);int on=g.indexOf(" ON "),to=g.indexOf(" TO ");if(on<0||to<0)continue;String scope=g.substring(on+4,to).replace("`","");Set<String> p=new HashSet<>(Arrays.asList(g.substring(6,on).split(", ")));if(scope.equals("*.*")||scope.equals(TARGET+".*")){boolean all=p.contains("ALL PRIVILEGES");cr|=all||p.contains("CREATE");in|=all||p.contains("INSERT");ref|=all||p.contains("REFERENCES");}if(scope.equals("*.*"))process|=p.contains("ALL PRIVILEGES")||p.contains("PROCESS");}}
  note("Grant check CREATE="+cr+" INSERT="+in+" REFERENCES="+ref+" PROCESS="+process);require(cr&&in&&ref&&process,"Required or observation privileges missing");quiet(c);save();Files.writeString(dir.resolve("preflight.md"),"# 执行前最后检查\n"+OffsetDateTime.now()+"\nFixed target=127.0.0.1:3306/"+TARGET+"\n"+log+"\nPASS：版本、字符集、空对象、直接授权、其他活跃会话/事务、两个文件SHA256符合。活动观察为时点快照，不能阻止不遵循协作锁的外部进程随后发起新请求。\n");
 }
 static void compareDdl(Connection c)throws Exception{
  String old=Files.readString(Path.of("tools/verification/baseline-show-create.txt"));
  for(String t:TABLES){String ddl;try(Statement s=c.createStatement();ResultSet r=s.executeQuery("SHOW CREATE TABLE `"+t+"`")){r.next();ddl=r.getString(2);}java.util.regex.Matcher m=java.util.regex.Pattern.compile("CREATE TABLE `"+t+"` \\([\\s\\S]*?\\) ENGINE=InnoDB[^\\r\\n]*").matcher(old);require(m.find(),"Approved actual DDL unavailable");String prior=m.group().replaceAll("AUTO_INCREMENT=\\d+\\s*","").replaceAll("\\|$","").replaceAll("\\s+"," ").trim();String current=ddl.replaceAll("AUTO_INCREMENT=\\d+\\s*","").replaceAll("\\s+"," ").trim();require(prior.equals(current),"Actual full structure differs "+t);note("SHOW_CREATE_BASELINE_MATCH "+t);}
 }
 public static void main(String[] args)throws Exception{
  require("YES_INITIALIZE_EMPTY_FORMAL_DB".equals(System.getenv("SMDS_ALLOW_PRODUCTION_INIT")),"Explicit production authorization required; no default operation");
  dir=Path.of(args[0]).toAbsolutePath();Files.createDirectories(dir);Path schema=Path.of("sql/schema.sql").toAbsolutePath(),datafile=Path.of("sql/data.sql").toAbsolutePath(),columns=Path.of("tools/verification/cases/expected-columns.tsv");db=TARGET;url="jdbc:mysql://127.0.0.1:3306/dormitory_management?serverTimezone=Asia/Shanghai&connectTimeout=5000&socketTimeout=30000";note("# 正式初始化逐项证据\nStart="+OffsetDateTime.now()+"\nFixed target=127.0.0.1:3306/"+TARGET);
  try(Connection c=open()){
   require(scalar(c,"SELECT GET_LOCK('smds_initialization_dormitory_management',0)")==1,"Initialization advisory lock already held");
   try{
    preflight(c,schema,datafile);quiet(c);files(schema,datafile);
    phase="schema";ddlStarted=true;note("schema client started; no --force; batch exits on first error");save();
    ProcessBuilder pb=new ProcessBuilder(System.getenv().getOrDefault("SMDS_MYSQL_CLIENT","mysql"),"--host=127.0.0.1","--port=3306","--protocol=TCP","--user="+databaseUser(),"--database=dormitory_management","--default-character-set=utf8mb4","--batch","--show-warnings");pb.environment().put("MYSQL_PWD",System.getenv("SMDS_TEST_PASSWORD"));pb.redirectInput(schema.toFile());Process proc=pb.start();pb.environment().remove("MYSQL_PWD");CompletableFuture<String> out=CompletableFuture.supplyAsync(()->{try{return new String(proc.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception e){throw new RuntimeException(e);}});CompletableFuture<String> err=CompletableFuture.supplyAsync(()->{try{return new String(proc.getErrorStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception e){throw new RuntimeException(e);}});require(proc.waitFor(60,TimeUnit.SECONDS),"mysql client timeout; stop and inspect process, do not retry");note("schema mysql client exit="+proc.exitValue()+"\nstdout="+out.get()+"\nstderr="+err.get());require(proc.exitValue()==0,"mysql schema client failed");
    phase="structure verification before data";structure(c,columns);compareDdl(c);for(String t:TABLES)check(c,"数据导入前空表 "+t,"SELECT COUNT(*) FROM `"+t+"`",0);ddlVerified=true;save();
    quiet(c);files(schema,datafile);phase="data transaction";c.setAutoCommit(false);
    try{
     String text=Files.readString(datafile);for(String segment:text.split(";\\s*(?:\\r?\\n|$)")){String sql=segment.replaceAll("(?m)^--[^\\r\\n]*","").trim();if(sql.isBlank()||sql.equalsIgnoreCase("START TRANSACTION")||sql.equalsIgnoreCase("COMMIT"))continue;require(sql.startsWith("INSERT INTO "),"Unexpected statement in approved data file");try(Statement s=c.createStatement()){int count=s.executeUpdate(sql);note("DATA_INSERT "+sql.substring(0,sql.indexOf('(')).trim()+" affected="+count);}}
     note("文件START TRANSACTION/COMMIT由同一JDBC事务接管，提交延后到一致性检查通过，未改文件；不记录INSERT中的哈希。");data(c);c.commit();committed=true;note("DATA COMMIT after validation");
    }catch(Exception e){c.rollback();note("DATA ROLLBACK explicitly executed");for(String t:TABLES)note("Post-rollback "+t+" rows="+scalar(c,"SELECT COUNT(*) FROM `"+t+"`"));throw e;}finally{c.setAutoCommit(true);}
    phase="post-commit verification";structure(c,columns);compareDdl(c);data(c);files(schema,datafile);passed=n;note("RESULT SUCCESS checks="+n+" End="+OffsetDateTime.now());save();System.out.println("INITIALIZATION_SUCCESS checks="+n);
   }finally{query(c,"SELECT RELEASE_LOCK('smds_initialization_dormitory_management')");save();}
  }catch(Exception e){failed=1;passed=n;note("STOP phase="+phase+" ddlStarted="+ddlStarted+" structureVerified="+ddlVerified+" dataCommitted="+committed);if(e instanceof SQLException){SQLException x=(SQLException)e;note("SQL error="+x.getErrorCode()+" state="+x.getSQLState()+" message="+x.getMessage());}else note("Error="+e.getMessage());try(Connection read=open()){query(read,"SELECT table_name,table_type FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY table_name");}catch(Exception ignored){note("Cannot inspect partial tables");}save();System.out.println("INITIALIZATION_STOPPED see evidence; no cleanup or retry");System.exit(2);}
 }
}

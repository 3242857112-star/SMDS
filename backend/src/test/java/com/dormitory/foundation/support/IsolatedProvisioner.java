package com.dormitory.foundation.support;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;

/** Explicit installation tool, not a Spring/Failsafe entry. Never invoked by any test. */
public final class IsolatedProvisioner {
    private static final Map<String,String> HASHES=Map.of(
            "01-admin-accounts.sql.template","C7834E51A4397048AA47E0929B80A13BF71C57DD7C673D93F0E6CEA462D518FE",
            "02-fixture-schema.sql.template","887E53EC570D42CDC4AA78BD73B99487D9C1E486490F7DE6C099432955BBB145",
            "03-runtime-grants.sql.template","E654B60A34BF02A637202683FC87B7CE81EC10D6E9D1E6997869383CB5019DCB",
            "04-lock-only-recovery.sql.template","30E3364F725DC36BB0630E20C7AD15D0EDD4F5BD6F077A9A3D3CC29F98489203");
    private static final String GUARD="SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='REQUIRES_APPROVED_ISOLATED_PROVISIONER';";
    private IsolatedProvisioner(){}
    public static void main(String[] args){
        try{run(args);}catch(Exception e){
            String safe=e instanceof SQLException s?"SQLState="+s.getSQLState()+" code="+s.getErrorCode():e.getClass().getSimpleName();
            System.err.println("ISOLATED_PROVISIONING_FAILED "+safe+"; preserve partial objects, inspect completed step log");System.exit(1);
        }
    }
    private static void run(String[] args)throws Exception{
        if(args.length!=2||!RealDatabaseAuthorization.REQUEST_ID.equals(args[0]))throw new IllegalArgumentException("APPROVAL_REQUIRED");
        Path scripts=Path.of(args[1]).toRealPath();Map<String,String> sql=new HashMap<>();
        for(var entry:HASHES.entrySet()){
            byte[] bytes=Files.readAllBytes(scripts.resolve(entry.getKey()));
            if(!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equalsIgnoreCase(entry.getValue()))throw new IllegalStateException("SCRIPT_HASH_MISMATCH");
            String text=new String(bytes,StandardCharsets.UTF_8);
            if(!text.contains(GUARD))throw new IllegalStateException("SCRIPT_GUARD_MISSING");
            sql.put(entry.getKey(),text.replace(GUARD,""));
        }
        BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        String admin=input.readLine(),adminSecret=input.readLine(),b=input.readLine(),c=input.readLine(),setup=input.readLine();
        if(admin==null||!admin.matches("[A-Za-z0-9_]{1,32}")
                ||admin.startsWith("smds_it_")||adminSecret==null||adminSecret.isEmpty())throw new IllegalArgumentException("EXPLICIT_PROVISIONING_ADMIN_REQUIRED");
        for(String secret:Arrays.asList(b,c,setup))if(secret==null||!secret.matches("[A-Za-z0-9_-]{6,128}"))throw new IllegalArgumentException("STRONG_PRIVATE_TEST_SECRETS_REQUIRED");
        if(new HashSet<>(List.of(b,c,setup)).size()!=3||List.of(b,c,setup).contains(adminSecret))throw new IllegalArgumentException("SECRETS_MUST_BE_DISTINCT");
        String accounts=sql.get("01-admin-accounts.sql.template").replace("{{B_PASSWORD}}",b).replace("{{C_PASSWORD}}",c).replace("{{SETUP_PASSWORD}}",setup);
        boolean started=false;
        try(Connection adminConnection=connect(admin,adminSecret,false)){
            try(Statement s=adminConnection.createStatement();ResultSet r=s.executeQuery("SELECT VERSION(), @@mandatory_roles")){
                if(!r.next()||!r.getString(1).equals("8.0.45")||!r.getString(2).isEmpty())throw new IllegalStateException("SERVER_OR_MANDATORY_ROLE_MISMATCH");
            }
            if(scalar(adminConnection,"SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='smds_test_member5_foundation_it'")!=0
                    ||scalar(adminConnection,"SELECT COUNT(*) FROM mysql.user WHERE User IN ('smds_it_member5_b','smds_it_member5_c','smds_it_setup_member5')")!=0){
                throw new IllegalStateException("PREEXISTING_TARGET_OR_ACCOUNTS_STOP");
            }
            try{
                started=true;execute(adminConnection,accounts,"admin");
                try(Connection setupConnection=connect("smds_it_setup_member5",setup,true)){
                    execute(setupConnection,sql.get("02-fixture-schema.sql.template"),"setup");
                }
                execute(adminConnection,sql.get("03-runtime-grants.sql.template"),"runtime-grants");
                System.out.println("ISOLATED_PROVISIONING_COMPLETED target=approved-test-schema; setup locked; secrets not saved");
            }catch(Exception e){
                if(started){try{execute(adminConnection,sql.get("04-lock-only-recovery.sql.template"),"lock-only-recovery");}
                    catch(Exception ignored){System.err.println("ACCOUNT_LOCK_RECOVERY_INCOMPLETE_ADMIN_REVIEW_REQUIRED");}}
                throw e;
            }
        }
    }
    private static Connection connect(String user,String secret,boolean catalog)throws SQLException{
        Properties p=new Properties();p.setProperty("user",user);p.setProperty("password",secret);
        p.setProperty("sslMode","REQUIRED");p.setProperty("allowPublicKeyRetrieval","false");
        p.setProperty("connectTimeout","5000");p.setProperty("socketTimeout","10000");p.setProperty("allowMultiQueries","false");
        return new com.mysql.cj.jdbc.Driver().connect("jdbc:mysql://127.0.0.1:3306/"+(catalog?IntegrationTargetPolicy.NAME:""),p);
    }
    private static int scalar(Connection c,String query)throws SQLException{try(Statement s=c.createStatement();ResultSet r=s.executeQuery(query)){r.next();return r.getInt(1);}}
    private static void execute(Connection c,String text,String label)throws SQLException{
        String body=text.lines().filter(l->!l.stripLeading().startsWith("--")).reduce("",(a,b)->a+"\n"+b);
        int index=0;
        for(String statement:body.split(";"))if(!statement.isBlank()){
            try(Statement s=c.createStatement()){s.execute(statement);}
            System.out.println("PROVISION_STEP "+label+"-"+(++index)+" completed");
        }
    }
}

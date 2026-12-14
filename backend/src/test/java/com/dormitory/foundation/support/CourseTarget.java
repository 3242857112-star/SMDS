package com.dormitory.foundation.support;

import java.net.URI;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.core.env.ConfigurableEnvironment;

final class CourseTarget {
    static final String DB="smds_test_member5_full_it", USER="smds_it_full_app";
    static final String APPROVAL="SMDS-COURSE-FULL-01";
    static final String BASE="jdbc:mysql://"+IntegrationTargetPolicy.HOST+":"+IntegrationTargetPolicy.PORT+"/";
    static final String OPTIONS="?sslMode=REQUIRED&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&connectTimeout=5000&socketTimeout=10000&autoReconnect=false&useServerPrepStmts=true";
    static final String URL=BASE+DB+OPTIONS;
    static void check(boolean ok) {
        if(!ok) throw new IllegalStateException("COURSE_GATE_BLOCKED");
    }
    static final class Permit {
        final String url;
        final boolean admin;
        private Permit(String url,boolean admin){this.url=url;this.admin=admin;}
        <T>T create(String actual,Supplier<T> factory){
            check(url.equals(actual));return factory.get();
        }
    }
    static Permit issue(String approval,String url,boolean admin,Set<String> keys){
        check(APPROVAL.equals(approval));
        for(String key:keys){
            check(!key.equalsIgnoreCase("CLASSPATH"));
            String k=key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
            check(!k.matches("(mavenopts|mavenargs|contextinitializer|loggingconfig|logback|spring|db|testdb|smds|jdbc|hikari|mysql|jndi|javanaming|datasource|serverport|serveraddress|mybatis|flyway|liquibase|javatooloptions|javaoptions|jdkjavaoptions|hikaricp|loaderpath).*"));
        }
        check(url!=null && url.startsWith("jdbc:mysql://"));
        URI u=URI.create(url.substring(5));
        check("127.0.0.1".equals(u.getHost()) && u.getPort()==3306 && u.getUserInfo()==null &&
            u.getFragment()==null && u.getRawPath().equals(admin?"/":"/"+DB)
            && url.equals(BASE+(admin?"":DB)+OPTIONS));
        return new Permit(url,admin);
    }
    static Permit local(boolean admin,String approval){
        var keys=new HashSet<>(System.getenv().keySet());
        keys.addAll(System.getProperties().stringPropertyNames());
        return TestDatabaseGuard.course(approval,admin?BASE+OPTIONS:URL,admin,keys);
    }
    static void spring(ConfigurableEnvironment env,Permit p){
        check(!p.admin && Arrays.equals(env.getActiveProfiles(),new String[]{"db"}));
        check(DB.equals(env.getProperty("DB_NAME")) && USER.equals(env.getProperty("spring.datasource.username"))
            && p.url.equals(env.getProperty("spring.datasource.url")) && "never".equals(env.getProperty("spring.sql.init.mode"))
            && "127.0.0.1".equals(env.getProperty("server.address")));
        for(var source:env.getPropertySources()) if(source instanceof org.springframework.core.env.EnumerablePropertySource<?> props)
            for(String raw:props.getPropertyNames()){
                String k=raw.replaceAll("[^a-zA-Z0-9]","").toLowerCase(Locale.ROOT);
                if(k.startsWith("springdatasource"))check(Set.of("springdatasourceurl","springdatasourceusername").contains(k));
                check(!k.startsWith("springjndi")&&!k.startsWith("springflyway")&&!k.startsWith("springliquibase"));
            }
    }
}

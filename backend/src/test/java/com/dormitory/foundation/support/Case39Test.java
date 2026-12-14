package com.dormitory.foundation.support;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class Case39Test {
 @Test void stageIsolation(){
  Case39.route(4,"POST","/api/accommodations/3/transfer");
  Case39.route(4,"GET","/api/accommodations/4/logs");
  for(String path:new String[]{"/api/accommodations/4/check-out","/api/repairs","/api/accommodations/2/transfer","/api/buildings"})
    assertThrows(IllegalStateException.class,()->Case39.route(4,"POST",path));
  assertThrows(IllegalStateException.class,()->Case39.route(5,"GET","/api/auth/me"));
 }
 @Test void exactOwnership(){
  var ids=new java.util.HashSet<String>();
  for(String spec:"sys_user:61001:61006 building:1:2 room:1:2 accommodation:1:4 accommodation_log:1:4".split(" ")){
    var p=spec.split(":");
    for(int i=Integer.parseInt(p[1]);i<=Integer.parseInt(p[2]);i++)ids.add(p[0]+":"+i);
  }
  Case39.verifyOwned(ids);
  ids.add("visitor:1");assertThrows(IllegalStateException.class,()->Case39.verifyOwned(ids));
  ids.remove("visitor:1");ids.remove("accommodation:4");
  assertThrows(IllegalStateException.class,()->Case39.verifyOwned(ids));
 }
}

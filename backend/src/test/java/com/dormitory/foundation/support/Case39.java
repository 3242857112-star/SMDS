package com.dormitory.foundation.support;
import java.sql.Connection;
import java.util.*;
import static com.dormitory.foundation.support.CourseTarget.*;

final class Case39 {
    static void route(int stage,String method,String path) {
        String route=method+" "+path;
        check(stage>=0 && stage<=4 && (Set.of("GET /api/auth/me","GET /api/auth/csrf","POST /api/auth/login").contains(route)
            || switch(stage) {
                case 1 -> route.equals("POST /api/buildings") || route.matches("GET /api/buildings/[12]");
                case 2 -> route.matches("GET /api/rooms(/[12])?");
                case 3 -> route.equals("GET /api/rooms") || route.equals("POST /api/accommodations/check-in")
                    || route.matches("GET /api/accommodations/[12](/logs)?");
                case 4 -> route.matches("GET /api/accommodations/([12]|[34]/logs)")
                    || route.matches("POST /api/accommodations/[13]/transfer");
                default -> false;
            }));
    }
    static void verifyOwned(Set<String> actual) {
        var expected=new HashSet<String>();
        for(int i=1;i<=6;i++) expected.add("sys_user:"+(61000+i));
        for(int i=1;i<=2;i++){expected.add("building:"+i);expected.add("room:"+i);}
        for(int i=1;i<=4;i++){expected.add("accommodation:"+i);expected.add("accommodation_log:"+i);}
        check(expected.equals(actual));
    }
    static void verify(Connection c)throws Exception {
        check(DB.equals(c.getCatalog()));
        check("1".equals(CourseOperator.single(c,"""
            SELECT (SELECT COUNT(*) FROM room)=2 AND
              (SELECT COUNT(*) FROM room WHERE (id=1 AND occupied_count=0) OR (id=2 AND occupied_count=2))=2 AND
              (SELECT COUNT(DISTINCT building_id) FROM room)=2 AND
              (SELECT COUNT(*) FROM accommodation)=4 AND
              (SELECT COUNT(*) FROM accommodation WHERE
                (id=1 AND student_id=61004 AND room_id=1 AND bed_no=1 AND status='TRANSFERRED') OR
                (id=2 AND student_id=61005 AND room_id=2 AND bed_no=1 AND status='ACTIVE') OR
                (id=3 AND student_id=61004 AND room_id=1 AND bed_no=2 AND status='TRANSFERRED') OR
                (id=4 AND student_id=61004 AND room_id=2 AND bed_no=2 AND status='ACTIVE'))=4 AND
              (SELECT COUNT(*) FROM accommodation_log)=4 AND
              (SELECT COUNT(*) FROM accommodation_log WHERE
                (action='CHECK_IN' AND accommodation_id IN (1,2)) OR
                (action='TRANSFER' AND student_id=61004 AND to_bed_no=2 AND from_room_id=1 AND
                ((source_accommodation_id=1 AND accommodation_id=3 AND from_bed_no=1 AND to_room_id=1) OR
                 (source_accommodation_id=3 AND accommodation_id=4 AND from_bed_no=2 AND to_room_id=2))))=4
            """)));
    }
}

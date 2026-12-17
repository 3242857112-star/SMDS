package com.dormitory.modules.visitor;

import java.time.LocalDateTime;

/** Implementations belong to the post-merge composition layer, never to an HTTP request. */
public interface VisitorPorts {
    enum Scope { SELF, MANAGED_BUILDINGS, ALL }

    record Actor(long id, Scope scope) {
        public Actor {
            if (id <= 0 || scope == null) throw new IllegalArgumentException("Invalid authenticated scope");
        }
    }

    record Page(long pageNum, int pageSize, boolean ascending, long offsetValue) {
        public Page(long pageNum, int pageSize, boolean ascending) {
            this(pageNum,pageSize,ascending,0);
        }

        public Page {
            offsetValue = Math.multiplyExact(pageNum - 1, pageSize);
        }
    }

    record Room(long id, long managerId, boolean buildingActive, boolean available) {}

    /** Future adapter uses CurrentUser and DataScopeService. */
    Actor requireActor();
    /** Future adapter uses ApiIds. */
    long parseId(String id);
    /** Future adapter uses PageRequest. */
    Page page(Long pageNum, Integer pageSize, String sort, String direction);
    /** Future adapter uses BusinessTime, producing controlled 400 for invalid input. */
    LocalDateTime parseTime(String text);
    String formatTime(LocalDateTime time);
    LocalDateTime now();

    /** Lock sys_user first and report ACTIVE STUDENT without exposing a missing/disabled distinction. */
    boolean lockStudent(long studentId);
    /** Preliminary read only. Return null when no active accommodation exists. */
    Long locateStay(long accommodationId, long studentId);
    boolean matchesLockedStay(long accommodationId, long studentId, long roomId);
    /** Lock building then room. Return a fresh authorization snapshot. */
    Room lockRoom(long roomId);
    /** Current locking read after student/building/room locks. */
    boolean lockAndCheckActiveAccommodation(long studentId, long roomId);
    /** Assert caller already holds the parent locks in this transaction. Do not acquire more locks here. */
    Room requireLockedRoom(long roomId);
}

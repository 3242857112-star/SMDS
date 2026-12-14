package com.dormitory.security.scope;

/** Mapper input derived from the authenticated data scope, never bound from an HTTP request. */
public record ScopeFilter(boolean unrestricted, Long studentId, Long managerId) {
    public ScopeFilter {
        if ((unrestricted ? 1 : 0) + (studentId != null ? 1 : 0) + (managerId != null ? 1 : 0) != 1) {
            throw new IllegalArgumentException("Invalid scope");
        }
    }

    public static ScopeFilter from(DataScope scope) {
        if (scope instanceof DataScope.Self self) return new ScopeFilter(false, self.userId(), null);
        if (scope instanceof DataScope.ManagedBuildings manager) return new ScopeFilter(false, null, manager.managerId());
        if (scope instanceof DataScope.All) return new ScopeFilter(true, null, null);
        throw new IllegalArgumentException("Missing scope");
    }

    public boolean includes(Long resourceStudentId, Long resourceManagerId) {
        return unrestricted || (studentId != null && studentId.equals(resourceStudentId))
                || (managerId != null && managerId.equals(resourceManagerId));
    }
}

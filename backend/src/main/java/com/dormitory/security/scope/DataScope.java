package com.dormitory.security.scope;

public sealed interface DataScope {
    record All() implements DataScope {}
    record Self(long userId) implements DataScope {}
    record ManagedBuildings(long managerId) implements DataScope {}
}

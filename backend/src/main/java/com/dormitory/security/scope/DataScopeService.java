package com.dormitory.security.scope;

import com.dormitory.security.CurrentUser;
import org.springframework.stereotype.Service;

@Service
public class DataScopeService {
    private final CurrentUser currentUser;

    public DataScopeService(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    public DataScope forCurrentUser() {
        var user = currentUser.require();
        return switch (user.role()) {
            case ADMIN -> new DataScope.All();
            case STUDENT -> new DataScope.Self(user.id());
            case DORM_MANAGER -> new DataScope.ManagedBuildings(user.id());
        };
    }
}

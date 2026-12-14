package com.dormitory.security.scope;

import com.dormitory.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ResourceAccessService {
    private final DataScopeService scopes;

    public ResourceAccessService(DataScopeService scopes) { this.scopes = scopes; }

    public ScopeFilter filter() { return ScopeFilter.from(scopes.forCurrentUser()); }

    public void requireAccess(Long resourceStudentId, Long resourceManagerId) {
        if (!filter().includes(resourceStudentId, resourceManagerId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "无权访问此资源");
        }
    }
}

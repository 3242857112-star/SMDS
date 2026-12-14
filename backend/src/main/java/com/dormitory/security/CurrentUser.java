package com.dormitory.security;

import java.util.Optional;
import com.dormitory.exception.BusinessException;
import com.dormitory.identity.Role;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component("sessionCurrentUser")
public class CurrentUser {
    public Optional<CurrentUserSnapshot> find() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof CurrentUserSnapshot user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public CurrentUserSnapshot require() {
        return find().orElseThrow(() -> new BusinessException(HttpStatus.UNAUTHORIZED, "请先登录"));
    }

    public CurrentUserSnapshot requireRole(Role role) {
        var user = require();
        if (user.role() != role) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "无权执行此操作");
        }
        return user;
    }
}

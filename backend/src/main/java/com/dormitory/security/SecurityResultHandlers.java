package com.dormitory.security;

import java.io.IOException;
import com.dormitory.response.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

@Component
class SecurityResultHandlers {
    private final ObjectMapper json;

    SecurityResultHandlers(ObjectMapper json) { this.json = json; }

    void write(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        String message = switch (status) {
            case 401 -> "请先登录";
            case 403 -> "无权执行此操作或CSRF令牌无效";
            case 404 -> "资源不存在";
            default -> "系统暂时不可用";
        };
        json.writeValue(response.getOutputStream(), Result.failure(status, message));
    }
}

package com.dormitory.security;

import java.nio.charset.StandardCharsets;
import com.dormitory.exception.BusinessException;
import com.dormitory.response.Result;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.*;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/auth")
class AuthController {
    private final AuthenticationService auth;
    private final CurrentUser currentUser;

    AuthController(AuthenticationService auth, CurrentUser currentUser) {
        this.auth = auth;
        this.currentUser = currentUser;
    }

    record Login(@NotBlank @Size(max = 64) String username, @NotEmpty @Size(max = 72) String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    record Token(String token, String headerName, String parameterName) {}

    @GetMapping("/csrf")
    ResponseEntity<Result<Token>> csrf(CsrfToken token) {
        return noStore(new Token(token.getToken(), token.getHeaderName(), token.getParameterName()));
    }

    @PostMapping("/login")
    ResponseEntity<Result<CurrentUserSnapshot>> login(@Valid @RequestBody Login input,
                                                     HttpServletRequest request, HttpServletResponse response) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请求参数错误");
        }
        return noStore(auth.login(input.username(), input.password(), request, response));
    }

    @PostMapping("/logout")
    ResponseEntity<Result<Void>> logout(HttpServletRequest request, HttpServletResponse response) {
        currentUser.require();
        auth.logout(request, response);
        return noStore(null);
    }

    @GetMapping("/me")
    ResponseEntity<Result<CurrentUserSnapshot>> me() { return noStore(currentUser.require()); }

    private static <T> ResponseEntity<Result<T>> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(value));
    }
}

package com.example.lab.auth;

import com.example.lab.common.AuthContext;
import com.example.lab.common.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final TokenResolver tokenResolver;

    @PostMapping("/login")
    public Result<AuthService.LoginResult> login(@Valid @RequestBody LoginRequest req,
                                                 HttpServletRequest request) {
        return Result.ok(authService.login(req.username(), req.password(), clientIp(request)));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        tokenResolver.extract(request).ifPresent(authService::logout);
        return Result.ok();
    }

    /** 演示页进入时用它判断"上次的 token 还能不能用"，顺便拿到最新信用分 */
    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        User user = authService.currentUser(AuthContext.userId());
        return Result.ok(Map.of(
                "userId", user.getId(),
                "username", user.getUsername(),
                "displayName", user.getDisplayName(),
                "role", user.getRole().name(),
                "creditScore", user.getCreditScore()));
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    /**
     * 取连接的真实来源地址作为限流维度。
     * X-Forwarded-For 只有确定自己在可信代理后面才能信 —— 直接读它等于把限流维度交给客户端伪造。
     */
    private static String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null ? "unknown" : remote;
    }
}
package com.example.lab.auth;

import com.example.lab.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class AuthService {

    /**
     * 用户名不存在时也跑一次 BCrypt 比对：否则"用户不存在"会明显快于"密码错"，
     * 攻击者用耗时差就能枚举出哪些用户名是真的。这个常量哈希只用来烧掉同样的 CPU 时间。
     */
    private static final String DUMMY_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenStore tokenStore;
    private final LoginAttemptLimiter attemptLimiter;

    @Value("${lab.token-ttl-minutes:120}")
    private long tokenTtlMinutes;

    public record LoginResult(String token, Long userId, String username,
                             String displayName, String role, int creditScore) {
    }

    public LoginResult login(String username, String password, String clientIp) {
        String limitKey = LoginAttemptLimiter.key(clientIp, username);
        if (attemptLimiter.isBlocked(limitKey)) {
            throw new BizException(HttpStatus.TOO_MANY_REQUESTS,
                    "登录失败次数过多，请 10 分钟后再试");
        }

        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            passwordEncoder.matches(password, DUMMY_HASH);
            attemptLimiter.recordFailure(limitKey);
            throw BizException.unauthorized("用户名或密码错误");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            attemptLimiter.recordFailure(limitKey);
            throw BizException.unauthorized("用户名或密码错误");
        }

        attemptLimiter.recordSuccess(limitKey);
        String token = tokenStore.issue(user.getId(), Duration.ofMinutes(tokenTtlMinutes));
        return new LoginResult(token, user.getId(), user.getUsername(),
                user.getDisplayName(), user.getRole().name(), user.getCreditScore());
    }

    public void logout(String token) {
        tokenStore.revoke(token);
    }

    public User currentUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> BizException.unauthorized("用户不存在，请重新登录"));
    }

    public User requireAdmin(Long userId) {
        User user = currentUser(userId);
        if (user.getRole() != Role.ADMIN) {
            throw BizException.forbidden("需要管理员权限");
        }
        return user;
    }
}
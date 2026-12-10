package com.example.lab.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内 Token 存储：token → (userId, 过期时间)。
 * 用 SecureRandom 而不是 Random：后者是可预测的线性同余，token 能被猜出来。
 * 不用 JWT 的理由：JWT 没法"提前失效"（登出、封号都要额外维护黑名单），
 * 而这个系统单机部署，内存 Map 一次哈希查询就够了，代价只是重启后要重新登录。
 */
@Slf4j
@Component
public class LocalTokenStore implements TokenStore {

    private record Session(Long userId, long expireAtMillis) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    @Override
    public String issue(Long userId, Duration ttl) {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        sessions.put(token, new Session(userId, System.currentTimeMillis() + ttl.toMillis()));
        return token;
    }

    @Override
    public Optional<Long> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Session s = sessions.get(token);
        if (s == null) {
            return Optional.empty();
        }
        if (s.expireAtMillis() < System.currentTimeMillis()) {
            sessions.remove(token);
            return Optional.empty();
        }
        return Optional.of(s.userId());
    }

    @Override
    public void revoke(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    /** 懒删除之外再定时清一遍，避免僵尸 token 一直占内存 */
    @Scheduled(fixedDelay = 60_000)
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        int before = sessions.size();
        sessions.entrySet().removeIf(e -> e.getValue().expireAtMillis() < now);
        int removed = before - sessions.size();
        if (removed > 0) {
            log.debug("purged {} expired tokens, {} alive", removed, sessions.size());
        }
    }
}
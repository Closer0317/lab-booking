package com.example.lab.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流：同一 (IP, 用户名) 10 分钟内失败 5 次就锁 10 分钟。
 *
 * 为什么不只按用户锁：只按用户名锁，攻击者换个账号名继续撞就行；
 * 只按 IP 锁，同宿舍共用出口 IP 的同学会被连坐。两个维度组合最贴近校园场景。
 * 代价是这仍是单机内存计数，多实例部署要换成 Redis 计数。
 */
@Slf4j
@Component
public class LoginAttemptLimiter {

    private static final int MAX_FAILURES = 5;
    private static final long WINDOW_MILLIS = 10 * 60 * 1000L;

    private record Window(int failures, long windowStartMillis) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public static String key(String ip, String username) {
        String safeUser = username == null ? "" : username.trim().toLowerCase();
        return (ip == null ? "unknown" : ip) + "|" + safeUser;
    }

    public boolean isBlocked(String key) {
        Window w = windows.get(key);
        if (w == null) {
            return false;
        }
        if (System.currentTimeMillis() - w.windowStartMillis() > WINDOW_MILLIS) {
            windows.remove(key);
            return false;
        }
        return w.failures() >= MAX_FAILURES;
    }

    public void recordFailure(String key) {
        long now = System.currentTimeMillis();
        windows.compute(key, (k, old) -> {
            if (old == null || now - old.windowStartMillis() > WINDOW_MILLIS) {
                return new Window(1, now);
            }
            return new Window(old.failures() + 1, old.windowStartMillis());
        });
    }

    public void recordSuccess(String key) {
        windows.remove(key);
    }

    /** 顺手清理过期窗口，否则 map 会随失败次数单调增长 */
    @Scheduled(fixedDelay = 300_000)
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        windows.entrySet().removeIf(e -> now - e.getValue().windowStartMillis() > WINDOW_MILLIS);
    }
}
package com.example.lab.common;

/**
 * 当前请求的登录用户。由 AuthInterceptor 在 preHandle 写入、afterCompletion 清理。
 * 用 ThreadLocal 是因为它和请求线程一一对应；异步/线程池里会丢，所以要显式传 userId。
 */
public final class AuthContext {

    private static final ThreadLocal<Long> CURRENT_USER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(Long userId) {
        CURRENT_USER.set(userId);
    }

    public static Long userId() {
        Long id = CURRENT_USER.get();
        if (id == null) {
            throw BizException.unauthorized("未登录");
        }
        return id;
    }

    public static void clear() {
        CURRENT_USER.remove();
    }
}
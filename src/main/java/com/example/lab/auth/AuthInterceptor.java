package com.example.lab.auth;

import com.example.lab.common.AuthContext;
import com.example.lab.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录拦截器：只拦 /api/**，静态页和 h2-console 放行。
 * 30 行搞定鉴权 —— 这个系统只有"登录/未登录"和"角色"两层概念，
 * 引一整套 Spring Security 反而要解释过滤链、CSRF、Session 策略为什么都用不上。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final TokenStore tokenStore;
    private final TokenResolver tokenResolver;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        Long userId = tokenResolver.extract(request)
                .flatMap(tokenStore::resolve)
                .orElseThrow(() -> BizException.unauthorized("未登录或登录已过期"));
        AuthContext.set(userId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        // 线程池复用线程，不清就会让下一个请求"凭空"拿到上一个用户的身份
        AuthContext.clear();
    }
}
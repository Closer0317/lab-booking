package com.example.lab.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 从请求里取 token：Authorization 头优先，其次 X-Token，最后 ?token=
 * （演示页里用 <a href> 下载/导出时带不了请求头，才需要第三种）。
 */
@Component
public class TokenResolver {

    public Optional<String> extract(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String t = auth.substring(7).trim();
            if (!t.isEmpty()) {
                return Optional.of(t);
            }
        }
        String xToken = request.getHeader("X-Token");
        if (xToken != null && !xToken.isBlank()) {
            return Optional.of(xToken.trim());
        }
        String queryToken = request.getParameter("token");
        if (queryToken != null && !queryToken.isBlank()) {
            return Optional.of(queryToken.trim());
        }
        return Optional.empty();
    }
}
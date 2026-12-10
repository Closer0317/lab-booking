package com.example.lab.auth;

import java.time.Duration;
import java.util.Optional;

/**
 * Token 存储抽象。现在是进程内实现；要部署成多实例，换一个 RedisTokenStore 即可，
 * 业务代码一行不用改。
 */
public interface TokenStore {

    String issue(Long userId, Duration ttl);

    Optional<Long> resolve(String token);

    void revoke(String token);
}
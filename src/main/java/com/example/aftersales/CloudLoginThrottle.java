package com.example.aftersales;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** 多实例共享的登录尝试限流。 */
@Component
@Profile("cloud")
public final class CloudLoginThrottle {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final StringRedisTemplate redis;

    public CloudLoginThrottle(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean allow(String accountId, String remoteAddress) {
        String account = "aftersales:auth:attempts:account:" + accountId.toUpperCase();
        String address = "aftersales:auth:attempts:ip:" + remoteAddress;
        return increment(account) <= 12 && increment(address) <= 60;
    }

    private long increment(String key) {
        Long count = redis.opsForValue().increment(key);
        if (count == null) throw new IllegalStateException("Redis 登录限流不可用");
        if (count == 1) redis.expire(key, WINDOW);
        return count;
    }
}

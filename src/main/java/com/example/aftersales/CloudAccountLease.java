package com.example.aftersales;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** 跨实例避免同一账号的追问上下文同时更新。 */
@Component
@Profile("cloud")
public final class CloudAccountLease {
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('del', KEYS[1]) else return 0 end", Long.class);
    private final StringRedisTemplate redis;

    public CloudAccountLease(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String acquire(String accountId) {
        String token = UUID.randomUUID().toString();
        Boolean acquired = redis.opsForValue().setIfAbsent(key(accountId), token, TTL);
        return Boolean.TRUE.equals(acquired) ? token : null;
    }

    public void release(String accountId, String token) {
        redis.execute(RELEASE, List.of(key(accountId)), token);
    }

    private static String key(String accountId) {
        return "aftersales:chat:account-lock:" + accountId;
    }
}

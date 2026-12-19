package com.leego.limit;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 限流与配额的唯一入口。令牌桶管分钟级速率，INCR 管单日总量。
 */
@Component
public class RateLimitService {

    /** allowed=false 时 retryAfterMillis 为下一次可重试的等待时间，-1 表示等不到。 */
    public record Decision(boolean allowed, long retryAfterMillis) {}

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<List> tokenBucket;

    public RateLimitService(StringRedisTemplate redis) {
        this.redis = redis;
        this.tokenBucket = new DefaultRedisScript<>();
        this.tokenBucket.setLocation(new ClassPathResource("lua/token_bucket.lua"));
        this.tokenBucket.setResultType(List.class);
    }

    /** 传 now=0 让脚本用 Redis 时钟，避免多实例时钟漂移。 */
    public Decision tryAcquire(String key, int capacity, double ratePerSecond) {
        List<?> result = redis.execute(tokenBucket, List.of(key),
                String.valueOf(capacity), String.valueOf(ratePerSecond), "0", "1");
        if (result == null || result.size() < 3) {
            return new Decision(true, 0);
        }
        boolean allowed = ((Number) result.get(0)).longValue() == 1;
        long retryAfter = ((Number) result.get(2)).longValue();
        return new Decision(allowed, retryAfter);
    }

    /** 当天第一次访问时设置 24 小时过期，返回是否仍在配额内。 */
    public boolean consumeDaily(String key, int limit) {
        return increment(key, Duration.ofHours(24)) <= limit;
    }

    /** 计数器自增，首次计数时设置 TTL。 */
    public long increment(String key, Duration ttl) {
        Long value = redis.opsForValue().increment(key);
        if (value != null && value == 1L) {
            redis.expire(key, ttl);
        }
        return value == null ? 0 : value;
    }

    public void reset(String key) {
        redis.delete(key);
    }

    public void lock(String key, Duration ttl) {
        redis.opsForValue().set(key, "1", ttl);
    }

    public boolean isLocked(String key) {
        return Boolean.TRUE.equals(redis.hasKey(key));
    }
}

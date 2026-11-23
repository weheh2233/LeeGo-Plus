package com.leego.index;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** 基于 Redis 的互斥锁，保证多实例下同一时刻只有一个索引同步任务在写。 */
@Component
public class IndexSyncLock {

    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) == ARGV[1] then
              return redis.call('del', KEYS[1])
            else
              return 0
            end
            """, Long.class);

    private final StringRedisTemplate redisTemplate;

    public IndexSyncLock(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /** 获取成功返回 token，失败返回 null。 */
    public String acquire(String key, Duration ttl) {
        String token = UUID.randomUUID().toString();
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, token, ttl);
        return Boolean.TRUE.equals(acquired) ? token : null;
    }

    /** 只释放自己持有的锁。 */
    public boolean release(String key, String token) {
        if (token == null) {
            return false;
        }
        Long released = redisTemplate.execute(UNLOCK_SCRIPT, List.of(key), token);
        return released != null && released > 0;
    }
}

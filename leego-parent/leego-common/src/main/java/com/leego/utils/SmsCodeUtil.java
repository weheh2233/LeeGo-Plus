package com.leego.utils;

import com.leego.constant.SmsType;
import com.leego.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * 短信验证码：按用途隔离存储，带发送间隔和错误锁定。
 * 演示环境没有短信通道，验证码只写日志，由运维从容器日志读取。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmsCodeUtil {

    private final StringRedisTemplate redisTemplate;

    private static final String CODE_PREFIX = "sms:code:";
    private static final String SEND_TIME_PREFIX = "sms:send_time:";
    private static final String FAIL_PREFIX = "sms:fail:";
    private static final String LOCK_PREFIX = "sms:lock:";

    private static final int CODE_LENGTH = 6;
    private static final long CODE_EXPIRE_MINUTES = 2;
    private static final long SEND_INTERVAL_SECONDS = 60;
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MINUTES = 10;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 生成验证码并写入 Redis。锁定期间直接拒绝，
     * 否则重新发码就能把错误计数洗掉，锁定等于摆设。
     */
    public void sendCode(String phone, SmsType type) {
        String lockKey = lockKey(type, phone);
        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
            throw new BusinessException(400, "尝试次数过多，请" + LOCK_MINUTES + "分钟后再试");
        }

        Long waitSeconds = redisTemplate.getExpire(SEND_TIME_PREFIX + phone, TimeUnit.SECONDS);
        if (waitSeconds != null && waitSeconds > 0) {
            throw new BusinessException(400, "请勿频繁发送验证码，请等待" + waitSeconds + "秒");
        }

        String code = generateRandomCode();
        redisTemplate.opsForValue().set(codeKey(type, phone), code, CODE_EXPIRE_MINUTES, TimeUnit.MINUTES);
        redisTemplate.opsForValue().set(SEND_TIME_PREFIX + phone, String.valueOf(System.currentTimeMillis()),
                SEND_INTERVAL_SECONDS, TimeUnit.SECONDS);
        log.info("短信验证码已生成: type={}, phone={}, code={}", type, phone, code);
    }

    /**
     * 校验验证码。错误累计到上限时作废验证码并锁定，
     * 锁定通过 BusinessException 直接反馈给用户。
     */
    public boolean verifyCode(String phone, SmsType type, String inputCode) {
        String lockKey = lockKey(type, phone);
        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
            throw new BusinessException(400, "尝试次数过多，请" + LOCK_MINUTES + "分钟后再试");
        }

        String codeKey = codeKey(type, phone);
        String failKey = FAIL_PREFIX + type.getCode() + ":" + phone;
        String storedCode = redisTemplate.opsForValue().get(codeKey);
        if (storedCode == null) {
            return false;
        }
        if (storedCode.equals(inputCode)) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(failKey);
            return true;
        }

        Long failures = redisTemplate.opsForValue().increment(failKey);
        if (failures != null && failures == 1L) {
            redisTemplate.expire(failKey, CODE_EXPIRE_MINUTES, TimeUnit.MINUTES);
        }
        if (failures != null && failures >= MAX_FAILURES) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(failKey);
            redisTemplate.opsForValue().set(lockKey, "1", LOCK_MINUTES, TimeUnit.MINUTES);
            log.warn("验证码连续错误{}次，锁定{}分钟: type={}, phone={}",
                    MAX_FAILURES, LOCK_MINUTES, type, phone);
            throw new BusinessException(400, "验证码错误次数过多，请" + LOCK_MINUTES + "分钟后再试");
        }
        return false;
    }

    private String codeKey(SmsType type, String phone) {
        return CODE_PREFIX + type.getCode() + ":" + phone;
    }

    private String lockKey(SmsType type, String phone) {
        return LOCK_PREFIX + type.getCode() + ":" + phone;
    }

    private String generateRandomCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(RANDOM.nextInt(10));
        }
        return code.toString();
    }
}

package com.leego.utils;

import com.leego.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * 短信验证码工具类
 * 
 * 基于Redis实现验证码的生成、存储、校验和频率限制
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmsCodeUtil {
    
    private final StringRedisTemplate redisTemplate;
    
    /** Redis中验证码的Key前缀 */
    private static final String SMS_CODE_PREFIX = "sms:code:";
    /** Redis中发送时间的Key前缀 */
    private static final String SMS_SEND_TIME_PREFIX = "sms:send_time:";
    
    /** 验证码长度（6位数字） */
    private static final int CODE_LENGTH = 6;
    /** 验证码有效期（2分钟） */
    private static final long CODE_EXPIRE_MINUTES = 2;
    /** 发送间隔时间（60秒） */
    private static final long SEND_INTERVAL_SECONDS = 60;
    
    /**
     * 生成并保存验证码
     * 
     * @param phone 手机号
     * @return 生成的验证码
     * @throws BusinessException 如果发送过于频繁
     */
    public String generateAndSaveCode(String phone) {
        // 检查发送频率限制
        String sendTimeKey = SMS_SEND_TIME_PREFIX + phone;
        
        Boolean hasKey = redisTemplate.hasKey(sendTimeKey);
        if (Boolean.TRUE.equals(hasKey)) {
            Long expireSeconds = redisTemplate.getExpire(sendTimeKey, TimeUnit.SECONDS);
            if (expireSeconds != null && expireSeconds > 0) {
                throw new BusinessException(400, "请勿频繁发送验证码，请等待" + expireSeconds + "秒");
            }
        }
        
        // 生成随机验证码
        String code = generateRandomCode();
        String codeKey = SMS_CODE_PREFIX + phone;
        
        // 保存验证码到Redis，设置2分钟过期
        redisTemplate.opsForValue().set(codeKey, code, CODE_EXPIRE_MINUTES, TimeUnit.MINUTES);
        // 记录发送时间，设置60秒过期（用于频率限制）
        redisTemplate.opsForValue().set(sendTimeKey, String.valueOf(System.currentTimeMillis()), 
            SEND_INTERVAL_SECONDS, TimeUnit.SECONDS);
        
        log.info("生成短信验证码: phone={}, code={}", phone, code);
        
        return code;
    }
    
    /**
     * 验证验证码
     * 
     * @param phone 手机号
     * @param inputCode 用户输入的验证码
     * @return 验证结果（true-成功，false-失败）
     */
    public boolean verifyCode(String phone, String inputCode) {
        String codeKey = SMS_CODE_PREFIX + phone;
        String storedCode = redisTemplate.opsForValue().get(codeKey);
        
        // 验证码不存在或已过期
        if (storedCode == null) {
            log.warn("验证码已过期或不存在: phone={}", phone);
            return false;
        }
        
        // 验证成功后删除验证码（一次性使用）
        boolean isValid = storedCode.equals(inputCode);
        if (isValid) {
            redisTemplate.delete(codeKey);
        }
        
        return isValid;
    }
    
    /**
     * 生成随机6位数字验证码
     * 
     * @return 6位数字字符串
     */
    private String generateRandomCode() {
        Random random = new Random();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(random.nextInt(10));
        }
        return code.toString();
    }
}

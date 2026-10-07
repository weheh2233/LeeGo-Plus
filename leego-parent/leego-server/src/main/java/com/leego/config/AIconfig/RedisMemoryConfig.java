package com.leego.config.AIconfig;

import com.alibaba.cloud.ai.memory.redis.RedissonRedisChatMemoryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedisMemoryConfig {

    //引入springframework的Value
    @Value("${spring.data.redis.host}")
    private String host;
    @Value("${spring.data.redis.port}")
    private int port;
    @Value("${spring.data.redis.password:}")
    private String password;
    @Value("${spring.data.redis.database:0}")
    private int database;

    /**
     * Redis 聊天记忆仓库
     */
    @Bean
    public RedissonRedisChatMemoryRepository redisChatMemoryRepository() {
        // Redis Stack 默认没有密码,如果 password 为空字符串则传 null
        String pwd = password.isEmpty() ? null : password;
        return RedissonRedisChatMemoryRepository.builder()
                .host(host)
                .port(port)
                .password(pwd)
                .database(database)
                .build();
    }

    /**
     * 内存聊天记忆仓库（默认启用，当 Redis 不可用时使用）
     */
//    @Bean
//    @ConditionalOnProperty(name = "redis.enabled", havingValue = "false", matchIfMissing = true)
//    public ChatMemoryRepository inMemoryChatMemoryRepository() {
//        return new InMemoryChatMemoryRepository();
//    }

    /**
     * 聊天记忆 Bean
     */
//    @Bean
//    public ChatMemory chatMemory(ChatMemoryRepository chatMemoryRepository) {
//        return MessageWindowChatMemory.builder()
//                .chatMemoryRepository(chatMemoryRepository)
//                .maxMessages(10)
//                .build();
//    }


}

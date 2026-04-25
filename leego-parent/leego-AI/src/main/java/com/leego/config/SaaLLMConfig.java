package com.leego.config;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.alibaba.cloud.ai.memory.redis.RedissonRedisChatMemoryRepository;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPooled;

@Configuration
public class SaaLLMConfig {
//    private final String DEEPSEEK_MODEL = "deepseek-v3";
    private final String QWEN_MODEL = "qwen-plus";
    private final String QWEN_3MODEL = "qwen3.6-max-preview";
    private final String QWEN_OMNI = "qwen3.5-omni-flash";

    private final String QWEN_EMBEDDING_MODEL = "text-embedding-v4";

    @Value("${spring.ai.dashscope.api-key:${DASHSCOPE_API_KEY:}}")
    private String apiKey;

    @Value("${spring.data.redis.host}")
    private String redisHost;

    @Value("${spring.data.redis.port}")
    private int redisPort;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;
    @Bean(name = "qwen")
    public ChatModel qwen(){
        return DashScopeChatModel.builder()
                .dashScopeApi(DashScopeApi.builder().apiKey(apiKey).build())
                .defaultOptions(DashScopeChatOptions.builder().model(QWEN_MODEL).build())
                .build();
    }

    @Bean(name = "qwen3")
    public ChatModel qwen3(){
        return DashScopeChatModel.builder()
                .dashScopeApi(DashScopeApi.builder().apiKey(apiKey).build())
                .defaultOptions(DashScopeChatOptions.builder().model(QWEN_3MODEL).build())
                .build();
    }

    @Bean(name = "qwenOmni")
    public ChatModel qwenOmni(){
        return DashScopeChatModel.builder()
                .dashScopeApi(DashScopeApi.builder().apiKey(apiKey).build())
                .defaultOptions(DashScopeChatOptions.builder().model(QWEN_OMNI).build())
                .build();
    }

//    @Bean(name = "deepseekChatClient")
//    public ChatClient deepseekChatClient(@Qualifier("deepSeek") ChatModel deepseek){
//        return
//                ChatClient.builder(deepseek)
//                        .defaultOptions(ChatOptions.builder().model(DEEPSEEK_MODEL).build())
//                        .build();
//    }

//    @Bean(name = "qwenChatClient")
//    public ChatClient qwenChatClient(@Qualifier("qwen") ChatModel qwen,
//                                     VectorStore vectorStore){
//
//        return ChatClient.builder(qwen)
//                        .defaultOptions(ChatOptions.builder().model(QWEN_MODEL).build())
//                         .build();
//    }
    
    @Bean(name = "qwenChatClient")
    public ChatClient qwenChatClient(@Qualifier("qwen") ChatModel qwen,
                                     RedissonRedisChatMemoryRepository redisChatMemoryRepository){
        MessageWindowChatMemory windowChatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(15) //上下文对话记录限20条
                .build();
        
        // ⚠️ 注意：不使用 RetrievalAugmentationAdvisor，因为 AIShopSearchServiceImpl 中已手动实现向量检索
        // 这样可以更灵活地控制检索策略和 Prompt 构建
        return ChatClient.builder(qwen)
                .defaultOptions(ChatOptions.builder().model(QWEN_MODEL).build())
                .defaultAdvisors(
                    MessageChatMemoryAdvisor.builder(windowChatMemory).build()
                    // 不添加 retrievalAugmentationAdvisor，避免重复检索
                )
                .build();
    }

    @Bean(name = "qwen3ChatClient")
    public ChatClient qwen3ChatClient(@Qualifier("qwen3") ChatModel qwen3,
                                     RedissonRedisChatMemoryRepository redisChatMemoryRepository){
        MessageWindowChatMemory windowChatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(15) //上下文对话记录限20条
                .build();

        // ⚠️ 注意：不使用 RetrievalAugmentationAdvisor，因为 AIShopSearchServiceImpl 中已手动实现向量检索
        // 这样可以更灵活地控制检索策略和 Prompt 构建
        return ChatClient.builder(qwen3)
                .defaultOptions(ChatOptions.builder().model(QWEN_3MODEL).build())
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(windowChatMemory).build()
                        // 不添加 retrievalAugmentationAdvisor，避免重复检索
                )
                .build();
    }

    @Bean(name = "qwenOmniChatClient")
    public ChatClient qwenOmniChatClient(@Qualifier("qwenOmni") ChatModel qwenOmniModel,
                                      RedissonRedisChatMemoryRepository redisChatMemoryRepository){
        MessageWindowChatMemory windowChatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(15) //上下文对话记录限20条
                .build();

        // ⚠️ 注意：不使用 RetrievalAugmentationAdvisor，因为 AIShopSearchServiceImpl 中已手动实现向量检索
        // 这样可以更灵活地控制检索策略和 Prompt 构建
        return ChatClient.builder(qwenOmniModel)
                .defaultOptions(ChatOptions.builder().model(QWEN_OMNI).build())
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(windowChatMemory).build()
                        // 不添加 retrievalAugmentationAdvisor，避免重复检索
                )
                .build();
    }

    // 1. 配置 Jedis 连接池（从配置文件读取）
    @Bean
    public JedisPooled jedisPooled() {
        String pwd = redisPassword.isEmpty() ? null : redisPassword;
        return new JedisPooled(redisHost, redisPort, null, pwd);
    }

    // 2. 配置 VectorStore
    // 注意：这里通过参数注入 EmbeddingModel，Spring 会自动寻找符合条件的 Bean
    // 如果有多个模型，请使用 @Qualifier("qwenEmbeddingModel") 指定
    @Bean
    public VectorStore redisVectorStore(JedisPooled jedisPooled, EmbeddingModel embeddingModel) {
        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                .indexName("custom-index")       // 对应 yml 配置
                .prefix("custom-prefix")                     // 对应 yml 配置
                .initializeSchema(true)             // 自动创建索引
                .build();
    }
}

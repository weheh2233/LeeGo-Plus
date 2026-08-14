package com.leego.config.AIconfig;

import com.alibaba.cloud.ai.memory.redis.RedissonRedisChatMemoryRepository;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.retry.RetryUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAI 兼容协议的聊天模型配置。
 * 首页聊天走 DeepSeek 官方 API；商品深度分析走 A6API。
 * DashScope 仅继续承担当前的 Embedding 与向量检索职责。
 */
@Configuration
public class OpenAiCompatibleChatConfig {

    @Value("${leego.ai.home-chat.base-url}")
    private String homeChatBaseUrl;

    @Value("${leego.ai.home-chat.api-key:}")
    private String homeChatApiKey;

    @Value("${leego.ai.home-chat.model}")
    private String homeChatModelName;

    @Value("${leego.ai.analysis.base-url}")
    private String analysisBaseUrl;

    @Value("${leego.ai.analysis.api-key:}")
    private String analysisApiKey;

    @Value("${leego.ai.analysis.model}")
    private String analysisModelName;

    @Bean("homeChatModel")
    public ChatModel homeChatModel(ObservationRegistry observationRegistry) {
        return createChatModel(homeChatBaseUrl, homeChatApiKey, homeChatModelName, 0.7, observationRegistry);
    }

    @Bean("analysisChatModel")
    public ChatModel analysisChatModel(ObservationRegistry observationRegistry) {
        return createChatModel(analysisBaseUrl, analysisApiKey, analysisModelName, 0.2, observationRegistry);
    }

    @Bean("analysisSessionChatMemory")
    public MessageWindowChatMemory analysisSessionChatMemory(RedissonRedisChatMemoryRepository redisChatMemoryRepository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(20)
                .build();
    }

    @Bean("homeChatClient")
    public ChatClient homeChatClient(
            @Qualifier("homeChatModel") ChatModel homeChatModel,
            RedissonRedisChatMemoryRepository redisChatMemoryRepository
    ) {
        MessageWindowChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(15)
                .build();

        return ChatClient.builder(homeChatModel)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();
    }

    @Bean("analysisChatClient")
    public ChatClient analysisChatClient(@Qualifier("analysisChatModel") ChatModel analysisChatModel) {
        return ChatClient.builder(analysisChatModel).build();
    }

    @Bean("analysisSessionChatClient")
    public ChatClient analysisSessionChatClient(@Qualifier("analysisChatModel") ChatModel analysisChatModel,
                                                @Qualifier("analysisSessionChatMemory")MessageWindowChatMemory memory) {
        return ChatClient.builder(analysisChatModel)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();
    }

    private ChatModel createChatModel(
            String baseUrl,
            String apiKey,
            String model,
            double temperature,
            ObservationRegistry observationRegistry
    ) {
        String normalizedApiKey = apiKey == null ? "" : apiKey.trim();
        if (!normalizedApiKey.startsWith("sk-")) {
            throw new IllegalStateException("DeepSeek API Key 未配置或格式错误，应为 sk- 开头且不要包含 Bearer 前缀");
        }

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(normalizedApiKey)
                .build();

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(temperature)
                .build();

        return new OpenAiChatModel(
                api,
                options,
                ToolCallingManager.builder().build(),
                RetryUtils.DEFAULT_RETRY_TEMPLATE,
                observationRegistry
        );
    }
}

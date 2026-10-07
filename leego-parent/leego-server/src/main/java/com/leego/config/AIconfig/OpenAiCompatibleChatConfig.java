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
 * 首页聊天与商品深度分析走阿里云百炼 DashScope（OpenAI 兼容协议）。
 * Embedding 与向量检索也走 DashScope（text-embedding-v4）。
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

    @Value("${leego.ai.home-chat.completions-path:/v1/chat/completions}")
    private String homeChatCompletionsPath;

    @Value("${leego.ai.analysis.completions-path:/v1/chat/completions}")
    private String analysisCompletionsPath;

    @Bean("homeChatModel")
    public ChatModel homeChatModel(ObservationRegistry observationRegistry) {
        return createChatModel(homeChatBaseUrl, homeChatApiKey, homeChatModelName, homeChatCompletionsPath, 0.7, observationRegistry);
    }

    @Bean("analysisChatModel")
    public ChatModel analysisChatModel(ObservationRegistry observationRegistry) {
        return createChatModel(analysisBaseUrl, analysisApiKey, analysisModelName, analysisCompletionsPath, 0.2, observationRegistry);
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
            String completionsPath,
            double temperature,
            ObservationRegistry observationRegistry
    ) {
        String normalizedApiKey = apiKey == null ? "" : apiKey.trim();
        if (normalizedApiKey.isEmpty()) {
            throw new IllegalStateException("LLM API Key 未配置，请在 application-local.yml 或 .env 中填写（如 DASHSCOPE_API_KEY）");
        }
        if (normalizedApiKey.toLowerCase().startsWith("bearer ")) {
            throw new IllegalStateException("LLM API Key 格式错误，不要包含 Bearer 前缀");
        }

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(normalizedApiKey)
                .completionsPath(completionsPath)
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

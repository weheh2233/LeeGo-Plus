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
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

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

    @Value("${leego.ai.home-chat.max-tokens:800}")
    private int homeChatMaxTokens;

    @Value("${leego.ai.analysis.max-tokens:8192}")
    private int analysisMaxTokens;

    @Bean("homeChatModel")
    public ChatModel homeChatModel(ObservationRegistry observationRegistry, RestClient.Builder restClientBuilder) {
        return createChatModel(homeChatBaseUrl, homeChatApiKey, homeChatModelName, homeChatCompletionsPath,
                0.7, homeChatMaxTokens, observationRegistry, restClientBuilder);
    }

    @Bean("analysisChatModel")
    public ChatModel analysisChatModel(ObservationRegistry observationRegistry, RestClient.Builder restClientBuilder) {
        return createChatModel(analysisBaseUrl, analysisApiKey, analysisModelName, analysisCompletionsPath,
                0.2, analysisMaxTokens, observationRegistry, restClientBuilder);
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
            int maxTokens,
            ObservationRegistry observationRegistry,
            RestClient.Builder restClientBuilder
    ) {
        String normalizedApiKey = apiKey == null ? "" : apiKey.trim();
        if (normalizedApiKey.isEmpty()) {
            throw new IllegalStateException("LLM API Key 未配置，请在 application-local.yml 或 .env 中填写（如 DASHSCOPE_API_KEY）");
        }
        if (normalizedApiKey.toLowerCase().startsWith("bearer ")) {
            throw new IllegalStateException("LLM API Key 格式错误，不要包含 Bearer 前缀");
        }

        // 同步调用挂在 RestClient 上，给一次模型调用设上限，避免线程被永远挂住
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(60));

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(normalizedApiKey)
                .completionsPath(completionsPath)
                .restClientBuilder(restClientBuilder.requestFactory(requestFactory))
                .build();

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(temperature)
                .maxTokens(maxTokens)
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

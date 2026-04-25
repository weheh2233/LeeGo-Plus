package com.leego.service.impl;

import com.leego.dto.AIChatRequest;
import com.leego.service.AIChatService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * AI聊天服务实现类
 */
@Slf4j
@Service
public class AIChatServiceImpl implements AIChatService {

    @Value("classpath:AI_prompts/ai-chat-prompt.txt")
    private Resource promptTemplateResource;

    private final ChatClient qwenChatClient;

    public AIChatServiceImpl(@Qualifier("qwenChatClient") ChatClient qwenChatClient) {
        this.qwenChatClient = qwenChatClient;
    }

    @Override
    public Flux<String> chat(AIChatRequest request) {
        try {
            log.info("收到AI聊天请求，消息数量: {}", 
                request.getMessages() != null ? request.getMessages().size() : 0);

            // 参数校验
            if (request.getMessages() == null || request.getMessages().isEmpty()) {
                return Flux.error(new IllegalArgumentException("消息列表不能为空"));
            }

            // 构建对话上下文
            ChatContext context = buildChatContext(request.getMessages());
            
            if (context.getUserPrompt().isEmpty()) {
                return Flux.error(new IllegalArgumentException("用户消息不能为空"));
            }

            log.debug("处理聊天请求 - 系统提示词: {}, 用户消息长度: {}", 
                context.getSystemPrompt() != null ? "已设置" : "未设置", 
                context.getUserPrompt().length());

            // 构建 Prompt
            Prompt prompt = buildPrompt(context);

            // 流式调用AI模型
            return qwenChatClient.prompt(prompt)
                    .stream()
                    .content()
                    .doOnNext(chunk -> log.debug("返回流式数据块: {}", chunk))
                    .doOnError(error -> log.error("聊天处理失败: {}", error))
                    .doOnComplete(() -> log.info("聊天流式响应完成"));

        } catch (Exception e) {
            log.error("AI聊天服务异常: {}", e.getMessage(), e);
            return Flux.error(new RuntimeException("AI聊天服务处理失败: " + e.getMessage()));
        }
    }

    /**
     * 构建聊天上下文
     */
    private ChatContext buildChatContext(List<Map<String, String>> messages) {
        StringBuilder userPromptBuilder = new StringBuilder();
        String systemPrompt = null;
        
        for (Map<String, String> msg : messages) {
            String role = msg.get("role");
            String content = msg.get("content");
            
            if (content == null || content.isEmpty()) {
                continue;
            }

            if ("system".equals(role)) {
                // 系统提示词
                systemPrompt = content;
            } else if ("user".equals(role)) {
                // 用户消息
                userPromptBuilder.append(content).append("\n");
            } else if ("assistant".equals(role)) {
                // AI助手的历史回复
                userPromptBuilder.append("AI助手: ").append(content).append("\n");
            }
        }

        return new ChatContext(systemPrompt, userPromptBuilder.toString().trim());
    }

    /**
     * 构建 Prompt
     */
    private Prompt buildPrompt(ChatContext context) {
        try {
            // 从文件读取系统提示词
            String systemPrompt = new String(promptTemplateResource.getInputStream().readAllBytes());
            
            StringBuilder promptBuilder = new StringBuilder();
            
            // 添加系统提示词
            promptBuilder.append(systemPrompt.trim()).append("\n\n");
            
            // 如果有用户提供的系统提示词，追加在后面
            if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
                promptBuilder.append(context.getSystemPrompt()).append("\n\n");
            }
            
            // 添加用户消息
            promptBuilder.append(context.getUserPrompt());
            
            log.debug("Prompt 构建成功，总长度: {}", promptBuilder.length());
            
            return new Prompt(promptBuilder.toString());
        } catch (Exception e) {
            log.error("❌ Prompt 构建失败: {}", e.getMessage(), e);
            // 如果读取文件失败，使用备用方案
            StringBuilder promptBuilder = new StringBuilder();
            if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
                promptBuilder.append(context.getSystemPrompt()).append("\n\n");
            }
            promptBuilder.append(context.getUserPrompt());
            return new Prompt(promptBuilder.toString());
        }
    }

    /**
     * 聊天上下文内部类
     */
    private static class ChatContext {
        private final String systemPrompt;
        private final String userPrompt;

        public ChatContext(String systemPrompt, String userPrompt) {
            this.systemPrompt = systemPrompt;
            this.userPrompt = userPrompt;
        }

        public String getSystemPrompt() {
            return systemPrompt;
        }

        public String getUserPrompt() {
            return userPrompt;
        }
    }
}

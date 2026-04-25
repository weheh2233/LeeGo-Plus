package com.leego.controller;

import com.leego.dto.AIChatRequest;
import com.leego.service.AIChatService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * AI智能对话控制器
 * 提供通用的AI聊天功能，支持流式输出
 */
@Slf4j
@RestController
@RequestMapping("/api/coze")
public class AIChatController {

    @Autowired
    private AIChatService aiChatService;

    /**
     * AI聊天接口（流式输出）
     * 支持完整的对话历史和多轮对话
     * 
     * @param request 聊天请求，包含消息历史、模型和温度参数
     * @return SSE流式响应，实时返回AI生成的内容
     */
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(@RequestBody AIChatRequest request) {
        log.info("收到AI聊天请求，消息数量: {}", 
            request.getMessages() != null ? request.getMessages().size() : 0);
        
        // 委托给Service层处理，并包装为SSE格式
        return aiChatService.chat(request)
                .map(chunk -> ServerSentEvent.<String>builder()
                        .data(chunk)
                        .build());
    }

    /**
     * 健康检查接口
     * 
     * @return 服务状态信息
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
            "status", "ok",
            "service", "AI Chat Service",
            "model", "qwen-plus",
            "timestamp", System.currentTimeMillis()
        );
    }
}

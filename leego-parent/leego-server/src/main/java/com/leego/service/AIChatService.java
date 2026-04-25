package com.leego.service;

import com.leego.dto.AIChatRequest;
import reactor.core.publisher.Flux;

/**
 * AI聊天服务接口
 */
public interface AIChatService {
    
    /**
     * AI聊天（流式输出）
     * 
     * @param request 聊天请求
     * @return SSE流式响应
     */
    Flux<String> chat(AIChatRequest request);
}

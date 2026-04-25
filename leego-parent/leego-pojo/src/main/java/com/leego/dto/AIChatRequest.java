package com.leego.dto;

import lombok.Data;
import java.util.List;
import java.util.Map;

/**
 * AI聊天请求DTO
 */
@Data
public class AIChatRequest {
    
    /**
     * 消息列表，包含 role 和 content
     * role: system, user, assistant
     */
    private List<Map<String, String>> messages;
    
    /**
     * 模型名称（可选）
     */
    private String model;
    
    /**
     * 温度参数，控制回答的创造性 (0.0-1.0)
     */
    private Double temperature;
}

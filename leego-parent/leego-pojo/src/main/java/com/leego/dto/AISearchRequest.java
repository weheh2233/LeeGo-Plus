package com.leego.dto;

import lombok.Data;
import java.math.BigDecimal;

/**
 * AI智能商品搜索请求DTO
 */
@Data
public class AISearchRequest {
    
    /**
     * 用户搜索关键词
     */
    private String keyword;
    
    /**
     * 用户预算
     */
    private Double budget;
    
    /**
     * 用户性别
     */
    private String gender;

    /**
     * 用户ID
     */
    private String userId;
}

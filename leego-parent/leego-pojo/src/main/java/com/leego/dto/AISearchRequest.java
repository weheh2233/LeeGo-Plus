package com.leego.dto;

import lombok.Data;

/**
 * AI智能商品搜索请求DTO
 * 注意：userId 从 JWT Token 中提取，不由客户端传递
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
}

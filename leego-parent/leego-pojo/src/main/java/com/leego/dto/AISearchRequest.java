package com.leego.dto;

import lombok.Data;

/**
 * AI智能商品搜索请求DTO
 * 注意：userId 从 JWT Token 中提取，不由客户端传递
 */
@Data
public class AISearchRequest {

    /**
     * 搜索会话ID。首次搜索为空；换一批时沿用首次响应返回的 queryId。
     */
    private String queryId;

    /**
     * 用户搜索关键词
     */
    private String keyword;

    /**
     * 用户预算
     */
    private Double budget;

    /**
     * 结果页码，从 1 开始。
     * 换一批时需要携带同一 queryId，并递增 pageNum。
     */
    private Integer pageNum = 1;

    /**
     * 每批返回的商品数量，默认 3。
     */
    private Integer pageSize = 3;
}

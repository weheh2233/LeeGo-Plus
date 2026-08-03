package com.leego.dto;

import lombok.Data;

/**
 * 商品分析请求DTO
 *
 * 安全设计：
 * - 只接收 productId，不接受客户端传递的商品信息
 * - userId 从 JWT Token 中提取
 * - 后端从 MySQL 查询商品事实数据
 */
@Data
public class ProductAnalyzeRequest {

    /**
     * 商品ID（必需）
     * 后端根据此ID从 product 和 platform_price 表查询商品事实
     */
    private Long productId;

    /**
     * 关联的搜索ID（可选）
     * 用于关联用户的搜索上下文
     */
    private String queryId;

    /**
     * 用户预算（可选）
     * 用于预算适配评分
     */
    private Double budget;
}

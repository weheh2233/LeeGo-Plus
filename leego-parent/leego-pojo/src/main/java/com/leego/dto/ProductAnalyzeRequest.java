package com.leego.dto;

import lombok.Data;

/**
 * 商品分析请求DTO
 *
 * 安全设计：
 * - 只接收 productId、queryId 和可选的本次分析预算，不接受客户端传递的商品信息
 * - userId 从 JWT Token 中提取
 * - 预算只用于本次分析计算，不回写搜索上下文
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
     * 关联的搜索ID（必需）
     * 用于关联用户的搜索上下文
     */
    private String queryId;

    /**
     * 本次分析的可选预算。
     * 为空时使用搜索记录中的预算；填写时只影响本次分析，不回写搜索上下文。
     */
    private Double budget;

}

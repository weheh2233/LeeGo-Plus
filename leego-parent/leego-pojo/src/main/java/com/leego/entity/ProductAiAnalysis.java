package com.leego.entity;

import lombok.Builder;
import lombok.Data;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品AI分析表
 * 存储基于程序评分和证据增强的个人消费决策分析结果
 */
@Data
public class ProductAiAnalysis implements Serializable {

    /** 主键ID */
    private Long id;

    /** 分析唯一标识 */
    private String analysisId;

    /** 商品ID */
    private Long productId;

    /** 用户ID */
    private Long userId;

    /** 关联的搜索ID */
    private String queryId;

    /** 用户预算 */
    private BigDecimal budget;

    /** 理购值 (0-100) */
    private Integer ligouValue;

    /** 理购等级 (推荐考虑/可以考虑/谨慎考虑/不建议当前购买) */
    private String ligouLevel;

    /** 评分明细 (JSON格式: {需求匹配: 35, 预算适配: 30, ...}) */
    private String scoreBreakdown;

    /** 证据置信度 (0-1) */
    private BigDecimal evidenceConfidence;

    /** AI生成的分析摘要 */
    private String summary;

    /** 风险提示列表 (JSON格式) */
    private String risks;

    /** 替代建议 (JSON格式) */
    private String alternatives;

    /** 使用的模型 */
    private String model;

    /** Prompt版本 */
    private String promptVersion;

    /** 评分规则版本 */
    private String scoringVersion;

    /** 创建时间 */
    private LocalDateTime createdAt;
}

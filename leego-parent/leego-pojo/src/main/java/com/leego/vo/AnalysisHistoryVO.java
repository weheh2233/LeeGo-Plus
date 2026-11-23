package com.leego.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 分析历史列表项：当前用户持久化的商品深度分析快照。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnalysisHistoryVO implements Serializable {

    /** 分析ID */
    private String analysisId;

    /** 商品ID */
    private Long productId;

    /** 商品名称；商品已删除时为空 */
    private String productName;

    /** 品牌 */
    private String brand;

    /** 分类 */
    private String category;

    /** 分析所属搜索上下文；为空时前端不能跳回分析页 */
    private String queryId;

    /** 本次分析使用的预算 */
    private BigDecimal budget;

    /** 理购值 */
    private Integer ligouValue;

    /** 理购等级 */
    private String ligouLevel;

    /** 分析摘要（列表只返回截断后的内容） */
    private String summary;

    /** 分析时间 */
    private LocalDateTime createdAt;
}

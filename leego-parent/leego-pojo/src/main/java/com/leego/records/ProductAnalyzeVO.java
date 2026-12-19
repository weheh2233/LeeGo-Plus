package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 商品分析响应 VO
 *
 * 包含：
 * - 从 MySQL 查询的商品事实（productId, name, brand, category, platforms）
 * - 程序化评分结果（ligouValue, ligouLevel）
 * - AI 生成的分析摘要（summary，P2 阶段完整实现）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProductAnalyzeVO {

    /** 当前用户本次分析的新ID；缓存命中也会生成新ID */
    private String analysisId;

    /** 生成本次分析所关联的搜索上下文ID */
    private String queryId;

    /** 商品ID */
    private Long productId;

    /** 商品名称 */
    private String productName;

    /** 品牌 */
    private String brand;

    /** 分类 */
    private String category;

    /** 最低价格 */
    private Double minPrice;

    /** 各平台价格列表 */
    private List<PlatformInfo> platforms;

    /** 理购值（0-100） */
    private Integer ligouValue;

    /** 理购等级 */
    private String ligouLevel;

    /** 分析摘要（P2 阶段由 AI 生成） */
    private String summary;

    /** 本次搜索记录中的预算 */
    private Double budget;

    private Double utilityScore;
    private Double marketFitScore;
    private Double marketPerformanceScore;
    private Double baseScore;
    private Double priceCoefficient;
    private String scoreMode;
    private Map<String, Double> utilityDetails;
    private Map<String, Double> marketFitDetails;
    private Map<String, Double> marketPerformanceDetails;
    private List<EvidenceInfo> usedEvidence;
    private List<String> usedEvidenceIds;
    private List<String> missingEvidence;
    private List<String> risks;
    private List<String> alternatives;
    private String legalWarning;
    private String culturalHeritage;
    private String zeroCostAlternative;

    /**
     * 平台价格信息
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PlatformInfo {
        /** 平台ID */
        private String platformId;
        /** 店铺名称 */
        private String shopName;
        /** 价格 */
        private Double price;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class EvidenceInfo {
        private String evidenceId;
        private String scope;
        private String title;
        private String content;
        private String sourceFile;
        private String sourceUrl;
        private Integer chunkIndex;
    }
}

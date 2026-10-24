package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * 当前推荐流程已经收集到的结构化条件快照。
 *
 * <p>该对象会序列化到 {@code analysis_session.recommendation_context}。它是会话的
 * 长期业务事实，不能只依赖 Redis ChatMemory；模型每轮只提交补丁，后端负责合并、
 * 清洗和判断是否达到可检索条件。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RecommendationContext {

    /** 当前 JSON 结构版本，修改字段结构时需要同步升级。 */
    public static final int CURRENT_SCHEMA_VERSION = 1;

    /** 当前 JSON 结构版本。 */
    private Integer schemaVersion;
    /** 当前条件生成的、可直接用于候选检索的文本。 */
    private String queryText;
    /** 目标商品类别及其来源。 */
    private SourcedText category;
    /** 用户预算上下限；预算不是推荐就绪的必填条件。 */
    private BudgetRange budget;
    /** 主要使用场景，例如通勤、宿舍或旅行。 */
    private List<String> useCases;
    /** 必须具备的功能或硬性条件。 */
    private List<String> mustHave;
    /** 用户优先考虑的软性偏好。 */
    private List<String> preferences;
    /** 用户明确表示不接受的条件。 */
    private List<String> exclude;
    /** 用户明确排除的商品主键。 */
    private List<Long> excludeProductIds;
    /** 用户提供但尚未由商品库验证的商品事实。 */
    private List<UserProvidedFact> userProvidedFacts;
    /** 为形成可执行检索条件而采用的显式假设。 */
    private List<String> assumptions;
    /** 当前尚未收集到的条件名称。 */
    private List<String> missingFields;

    public static RecommendationContext empty() {
        return RecommendationContext.builder()
                .schemaVersion(CURRENT_SCHEMA_VERSION)
                .useCases(List.of())
                .mustHave(List.of())
                .preferences(List.of())
                .exclude(List.of())
                .excludeProductIds(List.of())
                .userProvidedFacts(List.of())
                .assumptions(List.of())
                .missingFields(List.of())
                .build();
    }

    /** 带来源标记的单值条件，例如商品类别。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SourcedText {
        /** 条件文本内容。 */
        private String value;
        /** 条件来源：用户明确提供或从首次分析继承。 */
        private RecommendationSource source;
    }

    /** 带来源标记的预算上下限。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BudgetRange {
        /** 最低预算，允许为空。 */
        private BigDecimal min;
        /** 最高预算，允许为空。 */
        private BigDecimal max;
        /** 预算来源。 */
        private RecommendationSource source;
    }

    /** 用户提供的、暂未由商品库验证的事实。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UserProvidedFact {
        /** 事实所属对象，例如当前商品或用户想找的商品。 */
        private String subject;
        /** 事实字段名称，例如销量、续航或售后。 */
        private String field;
        /** 用户描述的事实值。 */
        private String value;
        /** 事实来源；当前通常为 USER。 */
        private RecommendationSource source;
    }
}

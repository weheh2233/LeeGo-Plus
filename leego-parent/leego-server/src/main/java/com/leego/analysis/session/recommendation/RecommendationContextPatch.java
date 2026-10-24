package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * 一轮用户消息提取出的推荐条件增量。
 *
 * <p>补丁只表达新增、删除或清空哪些条件，不代表完整上下文。后端将其合并到
 * {@link RecommendationContext} 后，再进行长度、数量、冲突和就绪状态校验。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RecommendationContextPatch {

    /** 本轮更新后的检索目标文本。 */
    private String queryText;
    /** 本轮识别出的商品类别。 */
    private RecommendationContext.SourcedText category;
    /** 本轮识别出的预算区间。 */
    private RecommendationContext.BudgetRange budget;
    /** 新增使用场景。 */
    private List<String> addUseCases;
    /** 删除使用场景。 */
    private List<String> removeUseCases;
    /** 新增硬性条件。 */
    private List<String> addMustHave;
    /** 删除硬性条件。 */
    private List<String> removeMustHave;
    /** 新增偏好。 */
    private List<String> addPreferences;
    /** 删除偏好。 */
    private List<String> removePreferences;
    /** 新增排除条件。 */
    private List<String> addExclude;
    /** 删除排除条件。 */
    private List<String> removeExclude;
    /** 新增排除商品 ID。 */
    private List<Long> addExcludeProductIds;
    /** 删除排除商品 ID。 */
    private List<Long> removeExcludeProductIds;
    /** 本轮新增的用户提供事实。 */
    private List<RecommendationContext.UserProvidedFact> userProvidedFacts;
    /** 按对象和字段定位要删除的用户提供事实。 */
    private List<FactKey> removeUserProvidedFacts;
    /** 本轮新增的显式假设。 */
    private List<String> assumptions;
    /** 本轮识别出的缺失条件名称。 */
    private List<String> missingFields;
    /** 需要整体清空的上下文字段。 */
    private Set<RecommendationContextField> clearFields;

    /** 用户提供事实的删除定位键。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FactKey {
        /** 事实所属对象。 */
        private String subject;
        /** 要删除的事实字段。 */
        private String field;
    }
}

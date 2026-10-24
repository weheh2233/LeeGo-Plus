package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.leego.analysis.session.state.AnalysisSessionIntent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * UpdateRecommendationContext Tool 的输入参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RecommendationContextUpdateCommand {

    /** 模型识别出的本轮用户意图。 */
    private AnalysisSessionIntent intent;
    /** 本轮从用户消息中提取出的推荐条件补丁。 */
    private RecommendationContextPatch patch;
    /** 是否清空旧推荐上下文并重新开始收集。 */
    private Boolean resetRecommendation;
    /** 模型建议助手本轮优先询问的条件主题。 */
    private RecommendationQuestionKey questionKey;
}

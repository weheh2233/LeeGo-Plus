package com.leego.analysis.session.recommendation;

import java.util.List;

/**
 * 后端对当前推荐条件是否可执行的判定结果。
 *
 * @param ready 是否满足正常检索条件，或已满足第三轮强制检索规则
 * @param forcedByRoundLimit 是否因为达到最多三轮补问而强制进入可检索状态
 * @param effectiveRoundCount 本次请求按已完成补问计算出的有效轮次
 * @param missingFields 当前仍缺失的条件名称
 */
public record RecommendationReadiness(
        /** 是否允许进入商品检索阶段。 */
        boolean ready,
        /** 是否由三轮上限触发强制就绪。 */
        boolean forcedByRoundLimit,
        /** 本次请求使用的有效补问轮次。 */
        int effectiveRoundCount,
        /** 尚未满足的条件字段。 */
        List<String> missingFields
) {
    public RecommendationReadiness {
        missingFields = missingFields == null ? List.of() : List.copyOf(missingFields);
    }
}

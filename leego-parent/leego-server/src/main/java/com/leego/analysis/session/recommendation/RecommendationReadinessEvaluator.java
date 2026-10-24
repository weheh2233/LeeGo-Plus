package com.leego.analysis.session.recommendation;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 推荐条件充分性判定器。
 *
 * <p>集中执行“检索文本 + 商品类别 + 至少一个选择信号”的规则，并在完成第三轮
 * 补问后允许带着已有可执行条件强制进入 READY。</p>
 */
@Component
public class RecommendationReadinessEvaluator {

    /** 推荐流程最多允许的关键补问轮次。 */
    public static final int MAX_CLARIFICATION_ROUNDS = 3;

    /** 用于规范化推荐上下文的合并器。 */
    private final RecommendationContextMerger contextMerger;

    public RecommendationReadinessEvaluator(RecommendationContextMerger contextMerger) {
        this.contextMerger = contextMerger;
    }

    public RecommendationReadiness evaluate(RecommendationContext context, int effectiveRoundCount) {
        if (effectiveRoundCount < 0 || effectiveRoundCount > MAX_CLARIFICATION_ROUNDS) {
            throw new IllegalArgumentException("推荐补问轮次必须在 0 到 3 之间");
        }

        RecommendationContext normalized = contextMerger.normalize(context);
        boolean hasQuery = normalized.getQueryText() != null;
        boolean hasCategory = normalized.getCategory() != null;
        // 选择信号至少覆盖两个不同维度（使用场景/硬性要求/偏好），
        // 避免模型只编造一个 useCase 就凑够条件直接出推荐。
        int signalDimensions = 0;
        if (!normalized.getUseCases().isEmpty()) signalDimensions++;
        if (!normalized.getMustHave().isEmpty()) signalDimensions++;
        if (!normalized.getPreferences().isEmpty()) signalDimensions++;
        boolean hasSelectionSignal = signalDimensions >= 2;
//推荐条件充分性判断
        List<String> missingFields = new ArrayList<>();
        if (!hasQuery) {
            missingFields.add("queryText");
        }
        if (!hasCategory) {
            missingFields.add("category");
        }
        if (!hasSelectionSignal) {
            missingFields.add("selectionSignal");
        }

        boolean normallyReady = hasQuery && hasCategory && hasSelectionSignal;
        boolean forcedByRoundLimit = !normallyReady
                && effectiveRoundCount == MAX_CLARIFICATION_ROUNDS
                && hasQuery
                && hasCategory;
        return new RecommendationReadiness(
                normallyReady || forcedByRoundLimit,
                forcedByRoundLimit,
                effectiveRoundCount,
                missingFields
        );
    }
}

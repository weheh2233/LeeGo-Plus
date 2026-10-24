package com.leego.analysis.session.message;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.leego.analysis.session.recommendation.RecommendationQuestionKey;

/**
 * 助手消息中用于描述响应业务类型的轻量元数据。
 *
 * @param responseKind 响应类型，用于区分解释、意图澄清、推荐补问和待检索状态
 * @param questionKey 本轮关键补问所针对的条件；非补问响应时为空
 * @param contextVersion 推荐上下文 Schema 版本
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AnalysisSessionResponseMetadata(
        /** 助手响应的业务类型。 */
        AnalysisSessionResponseKind responseKind,
        /** 本轮关键补问的字段类型。 */
        RecommendationQuestionKey questionKey,
        /** 推荐上下文的版本号。 */
        Integer contextVersion
) {
}

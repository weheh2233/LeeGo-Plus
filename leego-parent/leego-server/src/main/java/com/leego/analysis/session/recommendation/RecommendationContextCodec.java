package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * RecommendationContext 与数据库 JSON 之间的编解码器。
 *
 * <p>读取时会把空值转换为空上下文并统一规范化；写入时保证持久化的是经过
 * 合并器清洗后的结构。</p>
 *
 */
@Component
public class RecommendationContextCodec {

    /** JSON 序列化和反序列化组件。 */
    private final ObjectMapper objectMapper;
    /** 负责上下文默认值、长度和集合规范化。 */
    private final RecommendationContextMerger contextMerger;

    public RecommendationContextCodec(
            ObjectMapper objectMapper,
            RecommendationContextMerger contextMerger
    ) {
        this.objectMapper = objectMapper;
        this.contextMerger = contextMerger;
    }

    public RecommendationContext read(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return RecommendationContext.empty();
        }
        try {
            return contextMerger.normalize(objectMapper.readValue(json, RecommendationContext.class));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("推荐条件 JSON 无法解析", ex);
        }
    }

    public String write(RecommendationContext context) {
        try {
            return objectMapper.writeValueAsString(contextMerger.normalize(context));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("推荐条件 JSON 无法序列化", ex);
        }
    }
}

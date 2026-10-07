package com.leego.analysis.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.client.codec.Codec;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 助手响应元数据 JSON 编解码器。
 */

@Component
public class AnalysisSessionResponseMetadataCodec {

    /** JSON 序列化和反序列化组件。 */
    private final ObjectMapper objectMapper;

    public AnalysisSessionResponseMetadataCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String write(AnalysisSessionResponseMetadata metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("追问响应元数据无法序列化", ex);
        }
    }

    public Optional<AnalysisSessionResponseMetadata> read(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, AnalysisSessionResponseMetadata.class));
        } catch (JsonProcessingException ex) {
            return Optional.empty();
        }
    }
    //Codec 自己不负责计算轮次，它只是提供一个可靠的判断依据：上一条助手消息是不是关键补问？
    public boolean isRecommendationClarification(String json) {
        return read(json)
                .map(AnalysisSessionResponseMetadata::responseKind)
                .filter(AnalysisSessionResponseKind.RECOMMENDATION_CLARIFICATION::equals)
                .isPresent();
    }
}
//如果上一条确实是关键补问：
//上一轮助手：你主要在哪种场景使用？
//当前用户消息：主要是通勤
//那么本轮就计算：
//effectiveRoundCount = persistedRoundCount + 1
//但只有本轮最终生成成功后，数据库里的：
//round_count
//才真正增加。
//所以 Codec 自己不负责计算轮次，它只是提供一个可靠的判断依据：
//上一条助手消息是不是关键补问？
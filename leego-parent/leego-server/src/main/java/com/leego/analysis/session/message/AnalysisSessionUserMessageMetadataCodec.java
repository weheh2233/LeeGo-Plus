package com.leego.analysis.session.message;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.state.AnalysisSessionAction;
import org.springframework.stereotype.Component;

/**
 * 用户消息动作元数据 JSON 编解码器。
 */
@Component
public class AnalysisSessionUserMessageMetadataCodec {

    /** JSON 序列化和反序列化组件。 */
    private final ObjectMapper objectMapper;

    public AnalysisSessionUserMessageMetadataCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String write(AnalysisSessionAction action) {
        if (action == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(new AnalysisSessionUserMessageMetadata(action));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("用户追问动作无法序列化", ex);
        }
    }

    public AnalysisSessionAction readAction(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AnalysisSessionUserMessageMetadata.class).action();
            //将 JSON 字符串反序列化为 AnalysisSessionUserMessageMetadata 对象，并立即调用它的action()方法来获取其中的 AnalysisSessionAction 值。
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("用户追问动作无法解析", ex);
        }
    }
}

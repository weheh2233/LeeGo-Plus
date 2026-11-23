package com.leego.analysis.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.leego.analysis.agent.ProductAnalysisAgentResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructuredOutputJsonParserTest {

    private final StructuredOutputJsonParser parser = new StructuredOutputJsonParser(
            new ObjectMapper().registerModule(new ParameterNamesModule()));

    @Test
    void parsesValidJson() {
        String raw = """
                {"analysis":"音质不错","legalWarning":null,"culturalHeritage":null,
                "zeroCostAlternative":null,"risks":[],"alternatives":[],
                "scores":{"utility":{"functionProfessionalism":80,"durabilityAndLifespan":70,
                "performanceAndParameters":75},"marketFit":null,"marketPerformance":null},
                "usedEvidenceIds":[],"missingEvidence":[]}
                """;

        ProductAnalysisAgentResult result = parser.parse(raw, ProductAnalysisAgentResult.class);

        assertEquals("音质不错", result.analysis());
        assertEquals(80.0, result.scores().utility().functionProfessionalism());
    }

    @Test
    void escapesBareQuotesInsideStringValues() {
        // 复现线上报错：模型在中文文本里输出未转义的英文双引号
        String raw = """
                {"analysis":"所谓"旗舰"体验其实一般","legalWarning":null,"culturalHeritage":null,
                "zeroCostAlternative":null,"risks":["买前"必看"清单"],"alternatives":[],
                "scores":{"utility":{"functionProfessionalism":80,"durabilityAndLifespan":70,
                "performanceAndParameters":75},"marketFit":null,"marketPerformance":null},
                "usedEvidenceIds":[],"missingEvidence":[]}
                """;

        ProductAnalysisAgentResult result = parser.parse(raw, ProductAnalysisAgentResult.class);

        assertEquals("所谓\"旗舰\"体验其实一般", result.analysis());
        assertEquals("买前\"必看\"清单", result.risks().get(0));
    }

    @Test
    void extractsJsonFromMarkdownFence() {
        String raw = """
                ```json
                {"analysis":"ok","risks":[],"alternatives":[]}
                ```
                """;

        ProductAnalysisAgentResult result = parser.parse(raw, ProductAnalysisAgentResult.class);

        assertEquals("ok", result.analysis());
    }

    @Test
    void stripsTextAroundJsonObject() {
        String raw = "分析结果如下：\n{\"analysis\":\"ok\",\"risks\":[],\"alternatives\":[]}\n以上。";

        ProductAnalysisAgentResult result = parser.parse(raw, ProductAnalysisAgentResult.class);

        assertEquals("ok", result.analysis());
    }

    @Test
    void throwsWhenOutputHasNoCompleteObject() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> parser.parse("模型这次没有输出 JSON", ProductAnalysisAgentResult.class));

        assertTrue(error.getMessage().contains("没有完整的 JSON 对象"), error.getMessage());
    }
}

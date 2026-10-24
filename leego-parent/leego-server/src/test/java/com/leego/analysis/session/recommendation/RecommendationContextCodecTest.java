package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecommendationContextCodecTest {

    private final RecommendationContextCodec codec =
            new RecommendationContextCodec(new ObjectMapper(), new RecommendationContextMerger());

    @Test
    void readsLegacyEmptyJsonAsVersionedEmptyContext() {
        RecommendationContext context = codec.read("{}");

        assertEquals(RecommendationContext.CURRENT_SCHEMA_VERSION, context.getSchemaVersion());
        assertEquals(List.of(), context.getUseCases());
        assertEquals(List.of(), context.getUserProvidedFacts());
    }

    @Test
    void roundTripsNormalizedContext() {
        RecommendationContext context = RecommendationContext.builder()
                .queryText("  宿舍耳机  ")
                .category(RecommendationContext.SourcedText.builder()
                        .value(" 耳机 ")
                        .source(RecommendationSource.USER)
                        .build())
                .useCases(List.of("宿舍", "宿舍"))
                .build();

        RecommendationContext restored = codec.read(codec.write(context));

        assertEquals("宿舍耳机", restored.getQueryText());
        assertEquals("耳机", restored.getCategory().getValue());
        assertEquals(List.of("宿舍"), restored.getUseCases());
    }

    @Test
    void rejectsMalformedJsonAndUnsupportedSchemaVersion() {
        assertThrows(IllegalArgumentException.class, () -> codec.read("{bad json}"));
        assertThrows(IllegalArgumentException.class,
                () -> codec.read("{\"schemaVersion\":2}"));
    }
}

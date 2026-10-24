package com.leego.analysis.support;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AnalysisSemanticCacheKeyTest {

    @Test
    void exactKeyIgnoresUserAndQuerySession() {
        AnalysisSemanticCacheService service = service();
        AnalysisContext first = context(6L, "q_user_a", "301-500", "price-v1");
        AnalysisContext second = context(7L, "q_user_b", "301-500", "price-v1");

        assertEquals(service.exactCacheKey(first), service.exactCacheKey(second));
    }

    @Test
    void exactKeySeparatesBudgetAndPriceVersions() {
        AnalysisSemanticCacheService service = service();
        AnalysisContext budgetChanged = context(6L, "q_same", "501-1000", "price-v1");
        AnalysisContext priceChanged = context(6L, "q_same", "301-500", "price-v2");
        AnalysisContext original = context(7L, "q_other", "301-500", "price-v1");

        assertNotEquals(service.exactCacheKey(original), service.exactCacheKey(budgetChanged));
        assertNotEquals(service.exactCacheKey(original), service.exactCacheKey(priceChanged));
    }

    private AnalysisSemanticCacheService service() {
        AnalysisSemanticCacheService service = new AnalysisSemanticCacheService(null, null, null);
        ReflectionTestUtils.setField(service, "exactCachePrefix", "analysis-cache-exact:");
        ReflectionTestUtils.setField(service, "promptVersion", "product-analysis-agent-v2");
        ReflectionTestUtils.setField(service, "scoringVersion", "ligou-umw-v1");
        ReflectionTestUtils.setField(service, "evidenceIndexVersion", "analysis-evidence-v3-mock");
        return service;
    }

    private AnalysisContext context(Long userId, String queryId, String budgetBucket, String priceVersion) {
        Product product = new Product();
        product.setName("测试商品");
        product.setCategory("测试分类");
        return new AnalysisContext(
                56L,
                userId,
                queryId,
                "钙片",
                BigDecimal.valueOf(400),
                product,
                List.<PlatformPrice>of(),
                BigDecimal.valueOf(178),
                "商品内容",
                "缓存文本",
                budgetBucket,
                "content-v1",
                priceVersion
        );
    }
}

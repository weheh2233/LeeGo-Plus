package com.leego.analysis.agent;

import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;

import java.math.BigDecimal;
import java.util.List;

/**
 * 单次商品分析的可信运行时上下文，只在请求内存中存在。
 */
public record AnalysisContext(
        Long productId,
        Long userId,
        String queryId,
        String normalizedQuery,
        BigDecimal budget,
        Product product,
        List<PlatformPrice> platformPrices,
        BigDecimal minPrice,
        String productContent,
        String semanticCacheText,
        String budgetBucket,
        String contentVersion,
        String priceVersion
) {
    public boolean hasAvailablePrice() {
        return minPrice != null;
    }
}

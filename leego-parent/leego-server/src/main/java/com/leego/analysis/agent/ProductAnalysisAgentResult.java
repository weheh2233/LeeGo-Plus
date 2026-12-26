package com.leego.analysis.agent;

import cn.hutool.crypto.SecureUtil;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductMapper;
import com.leego.mapper.UserSearchRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
//分析结果打包json
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProductAnalysisAgentResult(
        String analysis,
        String legalWarning,
        String culturalHeritage,
        String zeroCostAlternative,
        List<String> risks,
        List<String> alternatives,
        LigouScoreInput scores,
        List<String> usedEvidenceIds,
        List<String> missingEvidence
) {
    @Component
    @RequiredArgsConstructor
    public static class ContextFactory {

        private final UserSearchRecordMapper searchRecordMapper;
        private final ProductMapper productMapper;
        private final PlatformPriceMapper platformPriceMapper;

        public AnalysisContext create(Long productId, Long userId, String queryId) {
            return create(productId, userId, queryId, null);
        }

        public AnalysisContext create(Long productId, Long userId, String queryId, Double budgetOverride) {
            if (productId == null || productId <= 0 || userId == null || queryId == null || queryId.isBlank()) {
                throw new IllegalArgumentException("商品ID和搜索上下文不能为空");
            }
            if (budgetOverride != null && (!Double.isFinite(budgetOverride) || budgetOverride <= 0)) {
                throw new IllegalArgumentException("本次分析预算必须是大于 0 的有限数值");
            }

            String normalizedQueryId = queryId.trim();
            UserSearchRecord searchRecord = searchRecordMapper.selectByQueryIdAndUserId(normalizedQueryId, userId);
            if (searchRecord == null) {
                throw new SecurityException("搜索上下文不存在或无权访问");
            }
            if (!containsProductId(searchRecord.getResultProductIds(), productId)) {
                throw new IllegalArgumentException("商品不属于当前搜索结果");
            }
            Double budgetValue = budgetOverride != null ? budgetOverride : searchRecord.getBudget();
            if (budgetValue != null && budgetValue <= 0) {
                throw new IllegalArgumentException("预算必须大于 0");
            }
            return buildContext(productId, userId, normalizedQueryId, searchRecord.getKeyword(), budgetValue);
        }

        public AnalysisContext createFromSnapshot(ProductAiAnalysis snapshot) {
            return buildContext(snapshot.getProductId(), snapshot.getUserId(), snapshot.getQueryId(),
                    "", snapshot.getBudget() == null ? null : snapshot.getBudget().doubleValue());
        }

        private AnalysisContext buildContext(Long productId, Long userId, String queryId,
                                             String keyword, Double budgetValue) {
            Product product = productMapper.selectById(productId);
            if (product == null) {
                throw new IllegalArgumentException("商品不存在");
            }

            List<PlatformPrice> prices = List.copyOf(platformPriceMapper.selectByProductId(productId));
            BigDecimal minPrice = prices.stream()
                    .map(PlatformPrice::getPrice)
                    .filter(Objects::nonNull)
                    .min(BigDecimal::compareTo)
                    .orElse(null);
            BigDecimal budget = budgetValue == null ? null : BigDecimal.valueOf(budgetValue);
            String productContent = buildProductContent(product, prices);

            return new AnalysisContext(
                    productId,
                    userId,
                    queryId,
                    nullToEmpty(keyword).trim(),
                    budget,
                    product,
                    prices,
                    minPrice,
                    productContent,
                    buildSemanticCacheText(keyword, budget, product),
                    budgetBucket(budget),
                    SecureUtil.sha256(productContent),
                    SecureUtil.sha256(buildPriceVersionSource(prices))
            );
        }

        private String buildProductContent(Product product, List<PlatformPrice> prices) {
            String priceContent = prices.isEmpty()
                    ? "暂无在售报价"
                    : prices.stream()
                    .map(price -> String.format("平台%s / %s：%s元",
                            price.getPlatformId(),
                            nullToEmpty(price.getShopName()),
                            price.getPrice() == null ? "未知" : price.getPrice().toPlainString()))
                    .collect(Collectors.joining("；"));

            return String.join("\n",
                    "商品名称：" + nullToEmpty(product.getName()),
                    "品牌：" + nullToEmpty(product.getBrand()),
                    "分类：" + nullToEmpty(product.getCategory()),
                    "平台报价：" + priceContent,
                    "详情概述：" + nullToEmpty(product.getDescription()),
                    "规格信息：" + nullToEmpty(product.getSpecification())
            );
        }

        private String buildSemanticCacheText(String query, BigDecimal budget, Product product) {
            return String.join("\n",
                    "搜索意图：" + nullToEmpty(query).trim(),
                    "预算档位：" + budgetBucket(budget),
                    "商品名称：" + nullToEmpty(product.getName()),
                    "商品分类：" + nullToEmpty(product.getCategory())
            );
        }

        private String buildPriceVersionSource(List<PlatformPrice> prices) {
            if (prices.isEmpty()) {
                return "NO_AVAILABLE_PRICE";
            }
            return prices.stream()
                    .map(price -> String.join("|",
                            String.valueOf(price.getPlatformId()),
                            price.getPrice() == null ? "" : price.getPrice().toPlainString(),
                            price.getUpdatedAt() == null ? "" : price.getUpdatedAt().toString()))
                    .collect(Collectors.joining("\n"));
        }

        private boolean containsProductId(String resultProductIds, Long productId) {
            if (resultProductIds == null || resultProductIds.isBlank()) {
                return false;
            }
            return Arrays.stream(resultProductIds.split(","))
                    .map(String::trim)
                    .filter(value -> !value.isBlank())
                    .anyMatch(value -> {
                        try {
                            return Objects.equals(Long.valueOf(value), productId);
                        } catch (NumberFormatException ignored) {
                            return false;
                        }
                    });
        }

        static String budgetBucket(BigDecimal budget) {
            if (budget == null) {
                return "NO_BUDGET";
            }
            if (budget.compareTo(BigDecimal.valueOf(100)) <= 0) {
                return "0-100";
            }
            if (budget.compareTo(BigDecimal.valueOf(300)) <= 0) {
                return "101-300";
            }
            if (budget.compareTo(BigDecimal.valueOf(500)) <= 0) {
                return "301-500";
            }
            if (budget.compareTo(BigDecimal.valueOf(1000)) <= 0) {
                return "501-1000";
            }
            return "1000+";
        }

        private String nullToEmpty(String value) {
            return value == null ? "" : value;
        }
    }
}

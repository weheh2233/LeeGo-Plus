package com.leego.analysis.support;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.ProductAiAnalysisMapper;
import cn.hutool.crypto.SecureUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
public class AnalysisSemanticCacheService {

    private static final int CACHE_TOP_K = 5;

    private final VectorStore cacheVectorStore;
    private final ProductAiAnalysisMapper analysisMapper;
    private final StringRedisTemplate redisTemplate;

    @Value("${leego.analysis.cache.enabled:true}")
    private boolean enabled;

    @Value("${leego.analysis.cache.similarity-threshold:0.88}")
    private double similarityThreshold;

    @Value("${leego.analysis.cache.ttl-seconds:604800}")
    private long ttlSeconds;

    @Value("${leego.analysis.cache.exact-prefix:analysis-cache-exact:}")
    private String exactCachePrefix;

    /** 语义缓存独立开关；关闭后只保留精确缓存，避免向量文档持续占用 Redis。 */
    @Value("${leego.analysis.cache.semantic-enabled:true}")
    private boolean semanticEnabled;

    @Value("${leego.analysis.prompt-version:product-analysis-agent-v1}")
    private String promptVersion;

    @Value("${leego.analysis.scoring-version:ligou-umw-v1}")
    private String scoringVersion;

    @Value("${leego.analysis.evidence-index-version:analysis-evidence-v1}")
    private String evidenceIndexVersion;

    public AnalysisSemanticCacheService(
            @Lazy @Qualifier("analysisCacheVectorStore") VectorStore cacheVectorStore,
            ProductAiAnalysisMapper analysisMapper,
            StringRedisTemplate redisTemplate
    ) {
        this.cacheVectorStore = cacheVectorStore;
        this.analysisMapper = analysisMapper;
        this.redisTemplate = redisTemplate;
    }

//查缓存
    public Optional<CacheHit> find(AnalysisContext context) {
        if (!enabled) {
            return Optional.empty();
        }//上面的配置 enabled如果是false，取反就是true那就走判断体内部，那就是说不用缓存，那就假装缓存没命中，后面自然会重新生成分析
//Optional 是 Java 里的一个“可能有值，也可能没值”的容器，用来减少直接写 null 判断。

        long startNanos = System.nanoTime();
        long earliestEpoch = Instant.now().minusSeconds(ttlSeconds).getEpochSecond();

        try {
            String analysisId = redisTemplate.opsForValue().get(exactCacheKey(context));
            if (analysisId != null && !analysisId.isBlank()) {
                ProductAiAnalysis snapshot = analysisMapper.selectByAnalysisId(analysisId);
                if (snapshot != null) {
                    log.info("商品分析精确缓存命中: productId={}, analysisId={}, elapsedMs={}",
                            context.productId(), analysisId, elapsedMillis(startNanos));
                    return Optional.of(new CacheHit(snapshot, 1.0));
                }
                redisTemplate.delete(exactCacheKey(context));//如果 Redis 里有 analysisId，但 MySQL 查不到对应记录（数据被清理、库重置、迁移），说明这是悬空指针。删掉它，避免以后每次都先命中一个无效 key。
            }
        } catch (Exception e) {
            log.warn("商品分析精确缓存查询失败，继续尝试语义缓存: productId={}", context.productId(), e);
        }

        if (!semanticEnabled) {
            log.debug("分析语义缓存已关闭: productId={}", context.productId());
            return Optional.empty();
        }

        SearchRequest request = SearchRequest.builder()
                .query(context.semanticCacheText())
                .topK(CACHE_TOP_K)
                .similarityThreshold(similarityThreshold)

                .build();

        try {
            for (Document document : cacheVectorStore.similaritySearch(request)) {
                String analysisId = metadataString(document, "analysisId");
                if (analysisId == null || !matchesCacheFilter(document, context, earliestEpoch)) {
                    continue;
                }
                ProductAiAnalysis snapshot = analysisMapper.selectByAnalysisId(analysisId);
                if (snapshot != null) {
                    double similarity = document.getScore() == null ? 0.0 : document.getScore();
                    long createdAtEpoch = metadataLong(document, "createdAtEpoch");
                    indexExact(context, analysisId, remainingTtlSeconds(createdAtEpoch));
                    log.info("商品分析缓存查询完成: productId={}, hit=true, similarity={}, elapsedMs={}",
                            context.productId(), similarity, elapsedMillis(startNanos));
                    return Optional.of(new CacheHit(snapshot, similarity));
                }
            }
        } catch (Exception e) {
            log.warn("分析语义缓存查询失败，降级为未命中: productId={}", context.productId(), e);
        }
        log.info("商品分析缓存查询完成: productId={}, hit=false, elapsedMs={}",
                context.productId(), elapsedMillis(startNanos));
        return Optional.empty();
    }

//写缓存
    public void index(AnalysisContext context, String analysisId) {
        if (!enabled || analysisId == null || analysisId.isBlank()) {
            return;
        }

        if (semanticEnabled) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("analysisId", analysisId);
            metadata.put("productId", context.productId());
            metadata.put("budgetBucket", context.budgetBucket());
            metadata.put("promptVersion", promptVersion);
            metadata.put("scoringVersion", scoringVersion);
            metadata.put("evidenceIndexVersion", evidenceIndexVersion);
            metadata.put("contentVersion", context.contentVersion());
            metadata.put("priceVersion", context.priceVersion());
            metadata.put("createdAtEpoch", Instant.now().getEpochSecond());

            Document document = Document.builder()
                    .id("analysis-cache-" + analysisId)
                    .text(context.semanticCacheText())
                    .metadata(metadata)
                    .build();
            long startNanos = System.nanoTime();
            try {
                cacheVectorStore.add(List.of(document));
                log.info("商品分析缓存索引完成: analysisId={}, elapsedMs={}",
                        analysisId, elapsedMillis(startNanos));
            } catch (Exception e) {
                log.warn("分析语义缓存写入失败，不影响本次结果: analysisId={}", analysisId, e);
            }
        } else {
            log.debug("分析语义缓存已关闭，仅写入精确缓存: analysisId={}", analysisId);
        }
        indexExact(context, analysisId);
    }

    public void indexExact(AnalysisContext context, String analysisId) {
        indexExact(context, analysisId, ttlSeconds);
    }

    private void indexExact(AnalysisContext context, String analysisId, long exactTtlSeconds) {
        if (!enabled || analysisId == null || analysisId.isBlank()) {
            return;
        }
        if (exactTtlSeconds <= 0) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    exactCacheKey(context),
                    analysisId,
                    java.time.Duration.ofSeconds(exactTtlSeconds));
        } catch (Exception e) {
            log.warn("商品分析精确缓存写入失败，不影响本次结果: analysisId={}", analysisId, e);
        }
    }

    public String promptVersion() {
        return promptVersion;
    }

    public String scoringVersion() {
        return scoringVersion;
    }

    /**
     * 与 buildFilter 等价的 Java 侧过滤：KNN 检索不携带 filter（绕开 Spring AI
     * 1.1.4 将复合 filter 与 KNN 拼接导致 RediSearch 语法错误的问题），
     * 返回后在此按同一组条件精确过滤。
     */
    private boolean matchesCacheFilter(
            Document document,
            AnalysisContext context,
            long earliestEpoch
    ) {
        return metadataLong(document, "productId") == context.productId()
                && context.budgetBucket().equals(metadataString(document, "budgetBucket"))
                && promptVersion.equals(metadataString(document, "promptVersion"))
                && scoringVersion.equals(metadataString(document, "scoringVersion"))
                && evidenceIndexVersion.equals(metadataString(document, "evidenceIndexVersion"))
                && context.contentVersion().equals(metadataString(document, "contentVersion"))
                && context.priceVersion().equals(metadataString(document, "priceVersion"))
                && metadataLong(document, "createdAtEpoch") >= earliestEpoch;
    }

    private String buildFilter(AnalysisContext context, long earliestEpoch) {
        return String.format(
                "productId == %d && budgetBucket == '%s' && promptVersion == '%s' "
                        + "&& scoringVersion == '%s' && evidenceIndexVersion == '%s' "
                        + "&& contentVersion == '%s' && priceVersion == '%s' && createdAtEpoch >= %d",
                context.productId(),
                escape(context.budgetBucket()),
                escape(promptVersion),
                escape(scoringVersion),
                escape(evidenceIndexVersion),
                escape(context.contentVersion()),
                escape(context.priceVersion()),
                earliestEpoch
        );
    }

    String exactCacheKey(AnalysisContext context) {
        // 分析内容跨用户共享：key 只由商品、查询、预算档位和版本组成，不包含 userId。
        String canonical = String.join("\n",
                String.valueOf(context.productId()),
                context.normalizedQuery(),
                context.budgetBucket(),
                promptVersion,
                scoringVersion,
                evidenceIndexVersion,
                context.contentVersion(),
                context.priceVersion());
        return exactCachePrefix + SecureUtil.sha256(canonical);
    }

    private String metadataString(Document document, String key) {
        Object value = document.getMetadata().get(key);
        return value == null ? null : value.toString();
    }

    private long metadataLong(Document document, String key) {
        Object value = document.getMetadata().get(key);
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private long remainingTtlSeconds(long createdAtEpoch) {
        if (createdAtEpoch <= 0) {
            return ttlSeconds;
        }
        return ttlSeconds - (Instant.now().getEpochSecond() - createdAtEpoch);
    }

    private String escape(String value) {
        return value.replace("'", "\\'");
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    public record CacheHit(ProductAiAnalysis snapshot, double similarity) {
    }
}

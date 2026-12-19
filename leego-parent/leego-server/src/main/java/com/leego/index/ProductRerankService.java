package com.leego.index;

import com.alibaba.cloud.ai.dashscope.rerank.DashScopeRerankOptions;
import com.alibaba.cloud.ai.document.DocumentWithScore;
import com.alibaba.cloud.ai.model.RerankModel;
import com.alibaba.cloud.ai.model.RerankRequest;
import com.alibaba.cloud.ai.model.RerankResponse;
import com.leego.entity.Product;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 商品候选 cross-encoder 重排。
 *
 * <p>RRF 只融合名次，无法判断语义相关性；这里用 DashScope rerank 模型对
 * 业务重排后的候选窗口做一次 cross-encoder 打分。失败时返回 empty，由调用方保留原排序。</p>
 */
@Slf4j
@Service
public class ProductRerankService {

    private final ObjectProvider<RerankModel> rerankModelProvider;
    private final String model;
    private final int topN;
    private final double minScore;

    public ProductRerankService(
            ObjectProvider<RerankModel> rerankModelProvider,
            @Value("${leego.rag.rerank.model:gte-rerank-v2}") String model,
            @Value("${leego.rag.rerank.top-n:30}") int topN,
            @Value("${leego.rag.rerank.min-score:0.0}") double minScore
    ) {
        this.rerankModelProvider = rerankModelProvider;
        this.model = model;
        this.topN = Math.max(1, topN);
        this.minScore = Math.max(0, minScore);
    }

    /**
     * @return empty 表示模型不可用或调用失败，调用方应回退原排序；
     *         {@code Optional.of(emptyList())} 表示模型可用但全部低于 minScore，应返回空结果。
     */
    public Optional<List<RerankHit>> rerank(String query, List<Product> products) {
        RerankModel rerankModel = rerankModelProvider.getIfAvailable();
        if (rerankModel == null || query == null || query.isBlank()
                || products == null || products.isEmpty()) {
            return Optional.empty();
        }

        List<Document> documents = new ArrayList<>(products.size());
        for (Product product : products) {
            documents.add(Document.builder()
                    .id(String.valueOf(product.getId()))
                    .text(ProductIndexContent.semanticText(product))
                    .build());
        }

        try {
            RerankRequest request = new RerankRequest(
                    query,
                    documents,
                    DashScopeRerankOptions.builder()
                            .model(model)
                            .topN(Math.min(topN, documents.size()))
                            .returnDocuments(true)
                            .build());
            RerankResponse response = rerankModel.call(request);
            List<DocumentWithScore> results = response == null ? null : response.getResults();
            if (results == null) {
                return Optional.empty();
            }

            List<RerankHit> hits = new ArrayList<>(results.size());
            double topScore = -1;
            int rejected = 0;
            for (DocumentWithScore result : results) {
                if (result == null || result.getOutput() == null
                        || result.getOutput().getId() == null) {
                    continue;
                }
                double score = result.getScore() == null ? 0 : result.getScore();
                topScore = Math.max(topScore, score);
                if (score < minScore) {
                    rejected++;
                    continue;
                }
                try {
                    hits.add(new RerankHit(Long.parseLong(result.getOutput().getId()), score));
                } catch (NumberFormatException ignored) {
                    // 非商品 id 忽略。
                }
            }
            log.info("[rerank] query={}, model={}, topScore={}, kept={}, rejected={}",
                    query, model, String.format(Locale.ROOT, "%.4f", topScore),
                    hits.size(), rejected);
            return Optional.of(hits);
        } catch (Exception ex) {
            log.warn("[rerank] 调用失败，回退原排序: query={}", query, ex);
            return Optional.empty();
        }
    }

    public record RerankHit(long productId, double score) {
    }
}
package com.leego.rag.eval;

import com.alibaba.cloud.ai.dashscope.rerank.DashScopeRerankOptions;
import com.alibaba.cloud.ai.document.DocumentWithScore;
import com.alibaba.cloud.ai.model.RerankModel;
import com.alibaba.cloud.ai.model.RerankRequest;
import com.alibaba.cloud.ai.model.RerankResponse;
import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.EvidenceIndexInitializer;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** 验证 DashScope RerankModel 是否可用以及分数形态，供接入前的校准使用。 */
@Tag("eval")
@ActiveProfiles("dev")
@SpringBootTest(
        classes = LeegoWebApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "leego.rag.index-sync.drain-initial-delay-ms=86400000",
                "leego.rag.index-sync.reconcile-initial-delay-ms=86400000",
                "logging.level.org.springframework.ai=INFO",
                "spring.main.banner-mode=off"
        }
)
class RerankDiagnosticTest {

    @MockitoBean
    private EvidenceIndexInitializer evidenceIndexInitializer;

    @MockitoBean
    private ProductIndexSyncScheduler productIndexSyncScheduler;

    @MockitoBean
    private AnalysisSessionRecovery analysisSessionRecovery;

    @Autowired
    private ObjectProvider<RerankModel> rerankModelProvider;

    @Test
    @Timeout(value = 5, unit = TimeUnit.MINUTES)
    void dumpsRerankScores() {
        RerankModel rerankModel = rerankModelProvider.getIfAvailable();
        Assumptions.assumeTrue(rerankModel != null, "没有可用的 RerankModel Bean");

        List<Document> documents = List.of(
                Document.builder().id("stove").text(
                        "商品名称: 九阳电磁炉家用多功能电磁灶智能大功率爆炒火锅官方SX22\n"
                                + "品牌: Joyoung/九阳\n分类: 电磁炉/陶炉").build(),
                Document.builder().id("tire").text(
                        "商品名称: 米其林汽车轮胎 225/45R17\n"
                                + "品牌: Michelin/米其林\n分类: 轮胎").build(),
                Document.builder().id("sunscreen").text(
                        "商品名称: 资生堂安耐晒小金瓶防晒乳 60ml\n"
                                + "品牌: 资生堂\n分类: 防晒").build(),
                Document.builder().id("mask").text(
                        "商品名称: 理肤泉清洁面膜100ml 敏感肌适用\n"
                                + "品牌: 理肤泉\n分类: 涂抹面膜").build()
        );

        for (String model : List.of("gte-rerank", "gte-rerank-v2", "qwen3-reranker-0.6b")) {
            try {
                RerankRequest request = new RerankRequest(
                        "九阳电磁炉",
                        documents,
                        DashScopeRerankOptions.builder()
                                .model(model)
                                .topN(documents.size())
                                .returnDocuments(true)
                                .build());
                RerankResponse response = rerankModel.call(request);
                System.out.println("[rerank-diag] model=" + model);
                for (DocumentWithScore result : response.getResults()) {
                    System.out.printf("[rerank-diag]   %s score=%.4f text=%s%n",
                            result.getOutput().getId(),
                            result.getScore() == null ? -1 : result.getScore(),
                            result.getOutput().getText().replace('\n', ' '));
                }
            } catch (Exception e) {
                System.out.println("[rerank-diag] model=" + model + " failed: " + e.getMessage());
            }
        }
    }
}
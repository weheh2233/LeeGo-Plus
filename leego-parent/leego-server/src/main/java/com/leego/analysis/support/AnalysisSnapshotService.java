package com.leego.analysis.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.analysis.agent.AnalysisContext;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.ProductAiAnalysisMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnalysisSnapshotService {

    private final ProductAiAnalysisMapper analysisMapper;
    private final AnalysisSemanticCacheService semanticCacheService;
    private final ObjectMapper objectMapper;

    @Value("${leego.ai.analysis.model}")
    private String analysisModel;

    @Transactional
    public Snapshot saveGenerated(
            AnalysisContext context,
            ProductAnalysisAgentService.AgentRun agentRun
    ) {
        ProductAnalysisAgentResult result = agentRun.result();
        AnalysisSnapshotPayload payload = new AnalysisSnapshotPayload(
                agentRun.calculationInput(),
                agentRun.calculation(),
                result.analysis(),
                result.risks(),
                result.alternatives(),
                agentRun.usedEvidence(),
                result.usedEvidenceIds(),
                result.missingEvidence(),
                result.legalWarning(),
                result.culturalHeritage(),
                result.zeroCostAlternative()
        );

        ProductAiAnalysis entity = new ProductAiAnalysis();
        entity.setAnalysisId(newAnalysisId());
        entity.setProductId(context.productId());
        entity.setUserId(context.userId());
        entity.setQueryId(context.queryId());
        entity.setBudget(context.budget());
        entity.setLigouValue(agentRun.calculation().ligouValue());
        entity.setLigouLevel(agentRun.calculation().ligouLevel());
        entity.setScoreBreakdown(writeJson(payload));
        entity.setSummary(result.analysis());
        entity.setRisks(writeJson(result.risks()));
        entity.setAlternatives(writeJson(result.alternatives()));
        entity.setModel(analysisModel);
        entity.setPromptVersion(semanticCacheService.promptVersion());
        entity.setScoringVersion(semanticCacheService.scoringVersion());
        long databaseStart = System.nanoTime();
        analysisMapper.insert(entity);
        long databaseMs = elapsedMillis(databaseStart);
        long cacheIndexStart = System.nanoTime();
        semanticCacheService.index(context, entity.getAnalysisId());
        log.info("商品分析快照保存完成: analysisId={}, databaseMs={}, cacheIndexMs={}",
                entity.getAnalysisId(), databaseMs, elapsedMillis(cacheIndexStart));
        return new Snapshot(entity, payload, false, null);
    }

    /**
     * 复用数据库中已存在的分析快照，不重新调用模型。
     */
    public Snapshot reuseExisting(ProductAiAnalysis entity) {
        AnalysisSnapshotPayload payload = readPayload(entity.getScoreBreakdown());
        return new Snapshot(entity, payload, false, null);
    }
    private AnalysisSnapshotPayload readPayload(String json) {
        try {
            return objectMapper.readValue(json, AnalysisSnapshotPayload.class);
        } catch (Exception e) {
            throw new IllegalStateException("缓存快照结构无法读取", e);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("分析快照序列化失败", e);
        }
    }

    private String newAnalysisId() {
        return "a_" + UUID.randomUUID().toString().replace("-", "");
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    public record Snapshot(
            ProductAiAnalysis entity,
            AnalysisSnapshotPayload payload,
            boolean cacheHit,
            Double cacheSimilarity
    ) {
    }
}

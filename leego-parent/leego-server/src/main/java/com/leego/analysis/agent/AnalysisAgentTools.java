package com.leego.analysis.agent;

import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.analysis.scoring.LigouValueCalculator;
import com.leego.analysis.support.EvidenceItem;
import com.leego.analysis.observability.AnalysisLogContext;
import com.leego.analysis.support.EvidenceSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单次分析专属工具实例。实例不作为 Spring 单例，避免不同请求共享商品上下文。
 */
@Slf4j
public class AnalysisAgentTools {

    private final AnalysisContext context;
    private final EvidenceSearchService evidenceSearchService;
    private final LigouValueCalculator calculator;
    private final AnalysisLogContext.Snapshot logContext;
    private final Set<String> returnedEvidenceIds = new HashSet<>();
    private final Map<String, EvidenceItem> returnedEvidence = new LinkedHashMap<>();
    private int evidenceSearchCount;
    private LigouCalculationResult calculationResult;
    private LigouScoreInput calculationInput;

    public AnalysisAgentTools(
            AnalysisContext context,
            EvidenceSearchService evidenceSearchService,
            LigouValueCalculator calculator
    ) {
        this.context = context;
        this.evidenceSearchService = evidenceSearchService;
        this.calculator = calculator;
        this.logContext = AnalysisLogContext.capture();
    }

    @Tool(description = "按当前商品或全局法规资料检索候选证据。只在现有商品信息不足以支持具体结论时调用，最多调用一次。")
    public List<EvidenceToolItem> searchEvidence(//未被使用很正常，因为这是在agent种调用的tools
            @ToolParam(description = "需要核验的具体事实或风险问题") String query,
            @ToolParam(description = "检索范围：PRODUCT、LAW 或 BOTH") String scope,
            @ToolParam(description = "返回数量，最大 5") int topK
    ) {
        try (AnalysisLogContext ignored = logContext.open()) {
            if (evidenceSearchCount >= 1) {
                throw new IllegalStateException("searchEvidence 最多只能调用一次");
            }
            evidenceSearchCount++;
            //工具复用
            List<EvidenceItem> results = evidenceSearchService.search(context, query, scope, topK);
            int rawResultCount = results.size();
            List<EvidenceItem> newResults = results.stream()
                    .filter(item -> item.evidenceId() != null
                            && !returnedEvidenceIds.contains(item.evidenceId()))
                    .toList();

            results.forEach(item -> {
                returnedEvidenceIds.add(item.evidenceId());
                returnedEvidence.put(item.evidenceId(), item);
            });
            log.info("event=analysis.tool.end tool=searchEvidence call={} rawResultCount={} resultCount={} duplicateCount={}",
                    evidenceSearchCount, rawResultCount, newResults.size(), rawResultCount - newResults.size());
            return newResults.stream()
                    .map(EvidenceToolItem::from)
                    .toList();
        }
    }

    @Tool(description = "按服务端提供的最低价和预算计算理购值。必须在完成 U、M 及可选 W 分项评分后调用一次；价格、预算、权重和等级由服务端控制。")
    public LigouCalculationResult calculateLigouValue(
            @ToolParam(description = "模型根据商品资料给出的 U、M、可选 W 分项分数") LigouScoreInput scores
    ) {
        try (AnalysisLogContext ignored = logContext.open()) {
            if (calculationResult != null) {
                throw new IllegalStateException("calculateLigouValue 只能调用一次");
            }
            long startNanos = System.nanoTime();
            calculationInput = scores;
            calculationResult = calculator.calculate(scores, context.minPrice(), context.budget());
            log.info("商品分析工具完成: tool=calculateLigouValue, productId={}, scoreMode={}, elapsedMs={}",
                    context.productId(), calculationResult.scoreMode(), elapsedMillis(startNanos));
            return calculationResult;
        }
    }

    public LigouCalculationResult calculationResult() {
        return calculationResult;
    }

    public LigouScoreInput calculationInput() {
        return calculationInput;
    }

    public int evidenceSearchCount() {
        return evidenceSearchCount;
    }

    public Set<String> returnedEvidenceIds() {
        return Set.copyOf(returnedEvidenceIds);
    }

    public List<EvidenceItem> usedEvidence(List<String> usedEvidenceIds) {
        if (usedEvidenceIds == null) {
            return List.of();
        }
        return usedEvidenceIds.stream()
                .map(returnedEvidence::get)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /**
     * 模型只需要证据身份和正文；来源文件、URL、分块序号保留在 returnedEvidence，
     * 最终响应仍会返回给前端，但不重复占用模型上下文。
     */
    public record EvidenceToolItem(
            String evidenceId,
            String scope,
            String title,
            String content
    ) {
        private static EvidenceToolItem from(EvidenceItem item) {
            return new EvidenceToolItem(item.evidenceId(), item.scope(), item.title(), item.content());
        }
    }
}

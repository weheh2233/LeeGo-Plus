package com.leego.controller;

import com.leego.dto.AISearchRequest;
import com.leego.analysis.observability.AnalysisLogContext;
import com.leego.dto.ProductAnalyzeRequest;
import com.leego.records.AISearchResult;
import com.leego.records.ProductAnalyzeVO;
import com.leego.result.Result;
import com.leego.service.AIShopSearchService;
import com.leego.service.ProductAnalysisService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;


/**
 * AI智能导购搜索控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/product")
public class AIShopSearchController {

    @Autowired
    @Qualifier("analysisExecutor")
    private ExecutorService analysisExecutor;

    @Autowired
    private AIShopSearchService aiShopSearchService;
    
    @Autowired
    private ProductAnalysisService productAnalysisService;

    /**
     * AI智能商品搜索与推荐
     *
     * @param request 搜索请求（JSON格式）；换一批需沿用首次响应的 queryId 并递增 pageNum
     *  userId 用户ID（从JWT Token中提取，可为null）
     * @return 商品推荐结果，包含 pageNum、pageSize、total 和 hasMore
     */
    @PostMapping("/search")
    public Result<AISearchResult> search(
            @Valid @RequestBody AISearchRequest request,
            HttpServletRequest httpRequest) {
        try {
            Long userId = (Long) httpRequest.getAttribute("userId");
            log.info("收到AI智能搜索请求: userId={}, keyword={}, budget={}",
                    userId, request.getKeyword(), request.getBudget());

            // 参数校验
            if (request.getKeyword() == null || request.getKeyword().trim().isEmpty()) {
                return Result.error(400, "请提供搜索关键词");
            }
            if (request.getPageNum() != null && request.getPageNum() < 1) {
                return Result.error(400, "pageNum 必须大于等于 1");
            }
            if (request.getPageSize() != null
                    && (request.getPageSize() < 1 || request.getPageSize() > 10)) {
                return Result.error(400, "pageSize 必须在 1 到 10 之间");
            }
            // 游客没有搜索会话记录，换一批会退化成重复结果
            if (userId == null && request.getPageNum() != null && request.getPageNum() > 1) {
                return Result.error(401, "换一批需要先登录");
            }
            if (request.getPageNum() != null
                    && request.getPageNum() > 1
                    && (request.getQueryId() == null || request.getQueryId().isBlank())) {
                return Result.error(400, "换一批时必须携带首次搜索返回的 queryId");
            }

            // 执行搜索（userId 可以为 null，表示未登录搜索）
            AISearchResult result = aiShopSearchService.search(request, userId);

            log.info("AI智能搜索成功: userId={}, 返回{}个商品", userId,
                    result.list() != null ? result.list().size() : 0);
            return Result.success(result);

        } catch (IllegalArgumentException e) {
            log.warn("AI智能搜索请求参数不合法: {}", e.getMessage());
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.error("AI智能搜索失败: {}", e.getMessage(), e);
            return Result.error("AI服务调用超时，请稍后再试");
        }
    }
    
    /**
     * AI深度决策分析（同步接口）
     *
     * @param request 分析请求（productId、queryId 和可选的本次分析预算）
     * @param httpRequest HTTP请求（用于获取 JWT 中的 userId）
     * @return 商品分析结果
     */
    @PostMapping("/analyze/sync")
    public Result<ProductAnalyzeVO> analyzeSync(
            @Valid @RequestBody ProductAnalyzeRequest request,
            HttpServletRequest httpRequest) {
        try {
            Long userId = (Long) httpRequest.getAttribute("userId");
            log.info("收到商品分析请求: userId={}, productId={}, queryId={}",
                    userId, request.getProductId(), request.getQueryId());

            if (userId == null) {
                return Result.error(401, "请先登录");
            }
            if (request.getProductId() == null
                    || request.getQueryId() == null
                    || request.getQueryId().isBlank()) {
                return Result.error(400, "商品ID和搜索上下文不能为空");
            }
            ProductAnalyzeVO result = productAnalysisService.analyzeProduct(
                    request.getProductId(),
                    userId,
                    request.getQueryId(),
                    request.getBudget()
            );

            log.info("商品分析成功: userId={}, productId={}, ligouValue={}",
                    userId, request.getProductId(), result.getLigouValue());
            return Result.success(result);

        } catch (SecurityException e) {
            log.warn("商品分析无权访问: {}", e.getMessage());
            return Result.error(403, e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("商品分析参数不合法: {}", e.getMessage());
            return Result.error(400, e.getMessage());
        } catch (Exception e) {
            log.error("商品分析失败: {}", e.getMessage(), e);
            return Result.error("商品分析服务调用失败，请稍后再试");
        }
    }

    /**
     * AI深度决策分析（SSE 流式输出）。
     *
     * <p>分析 Agent 使用结构化 JSON 和工具调用，因此这里流式传输分析阶段与最终结果，
     * 不直接把未完成的 JSON token 暴露给客户端。</p>
     */
    @PostMapping(value = "/analyze", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter analyze(
            @Valid @RequestBody ProductAnalyzeRequest request,
            HttpServletRequest httpRequest) {
        try (AnalysisLogContext ignored = AnalysisLogContext.open(request.getProductId())) {
            return analyzeWithContext(request, httpRequest);
        }
    }

    private SseEmitter analyzeWithContext(ProductAnalyzeRequest request, HttpServletRequest httpRequest) {
        SseEmitter emitter = new SseEmitter(180_000L);
        AtomicBoolean clientClosed = new AtomicBoolean(false);
        Long userId = (Long) httpRequest.getAttribute("userId");

        if (userId == null) {
            sendAnalysisError(emitter, 401, "请先登录");
            return emitter;
        }
        if (request.getProductId() == null
                || request.getQueryId() == null
                || request.getQueryId().isBlank()) {
            sendAnalysisError(emitter, 400, "商品ID和搜索上下文不能为空");
            return emitter;
        }





        if (!sendAnalysisStatus(emitter, clientClosed, "queued", "已接收分析任务")) {
            completeQuietly(emitter);
            return emitter;
        }
        Future<?> future ;

        try {
            future=analysisExecutor.submit(AnalysisLogContext.wrap(() -> {
                try {
                    if (!sendAnalysisStatus(emitter, clientClosed, "context", "正在读取商品信息与搜索条件")) {
                        return;
                    }
                    if (!sendAnalysisStatus(emitter, clientClosed, "evidence", "正在检索商品证据与平台价格")) {
                        return;
                    }
                    // 通道已断时不再调用分析服务，避免客户端离开后继续消耗模型 token。
                    if (clientClosed.get()) {
                        return;
                    }
                    ProductAnalyzeVO result = productAnalysisService.analyzeProduct(
                            request.getProductId(), userId, request.getQueryId(), request.getBudget());
                    if (!sendAnalysisStatus(emitter, clientClosed, "scoring", "正在计算理购值与风险结论")) {
                        return;
                    }
                    emitter.send(SseEmitter.event()
                            .name("result")
                            .data(Result.success(result), MediaType.APPLICATION_JSON));
                    emitter.send(SseEmitter.event().name("done").data(Map.of("complete", true)));
                    emitter.complete();
                    log.info("商品分析 SSE 完成: userId={}, productId={}, ligouValue={}",
                            userId, request.getProductId(), result.getLigouValue());
                } catch (ResponseStatusException error) {
                    // 配额、限流等业务状态要原样告诉前端，不能统一包成 500
                    sendAnalysisError(emitter, error.getStatusCode().value(),
                            error.getReason() == null ? "请求失败" : error.getReason());
                } catch (Exception error) {
                    if (clientClosed.get() || isClientDisconnected(error)) {
                        clientClosed.set(true);
                        log.debug("商品分析 SSE 因客户端断开而终止: productId={}", request.getProductId());
                        completeQuietly(emitter);
                        return;
                    }
                    log.error("商品分析 SSE 失败: productId={}", request.getProductId(), error);
                    sendAnalysisError(emitter, 500, "商品分析服务调用失败，请稍后再试");
                }

            }));
        } catch (RejectedExecutionException e) {
            log.warn("event=analysis.sse.rejected reason=queue-full");
            sendAnalysisError(emitter,429,"当前分析任务较多，请稍后再试");
            return  emitter;
        }


        emitter.onTimeout(AnalysisLogContext.wrap(() -> {
            clientClosed.set(true);
            future.cancel(true);
            log.warn("event=analysis.sse.timeout");
            completeQuietly(emitter);
        }));
        emitter.onError(AnalysisLogContext.wrap(error -> {
            // 浏览器关闭、刷新或前端 abort 都会走到这里，属于正常断开，不按服务端故障处理。
            clientClosed.set(true);
            future.cancel(true);
            log.debug("商品分析 SSE 连接已断开: productId={}", request.getProductId(), error);
        }));

        return emitter;
    }

    /**
     * 推送分析状态。客户端已断开时返回 false，调用方应立即结束流程。
     */
    private boolean sendAnalysisStatus(SseEmitter emitter, AtomicBoolean clientClosed,
                                       String stage, String message) {
        if (clientClosed.get()) {
            return false;
        }
        try {
            emitter.send(SseEmitter.event().name("status").data(Map.of(
                    "stage", stage,
                    "message", message
            )));
            return true;
        } catch (Exception error) {
            clientClosed.set(true);
            log.debug("分析 SSE 推送失败，客户端可能已断开: stage={}", stage, error);
            return false;
        }
    }

    /** 客户端断开时响应通道已不可写，不能再把异常交给全局处理器尝试写 Result。 */
    private boolean isClientDisconnected(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof AsyncRequestNotUsableException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // 连接已断开时 complete 也可能失败，属于预期情况。
        }
    }

    private void sendAnalysisError(SseEmitter emitter, int code, String message) {
        try {
            emitter.send(SseEmitter.event().name("error").data(Map.of(
                    "code", code,
                    "message", message
            )));
        } catch (Exception error) {
            log.debug("分析 SSE 错误事件发送失败", error);
        } finally {
            completeQuietly(emitter);
        }
    }
}

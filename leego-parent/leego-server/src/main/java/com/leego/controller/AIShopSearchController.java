package com.leego.controller;

import com.leego.dto.AISearchRequest;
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
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.CompletableFuture;


/**
 * AI智能导购搜索控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/product")
public class AIShopSearchController {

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
     * @param request 分析请求（只包含 productId, queryId）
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
                    request.getQueryId()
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
        SseEmitter emitter = new SseEmitter(180_000L);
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

        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> log.warn("商品分析 SSE 连接异常: productId={}", request.getProductId(), error));

        sendAnalysisStatus(emitter, "queued", "已接收分析任务");
        CompletableFuture.runAsync(() -> {
            try {
                sendAnalysisStatus(emitter, "context", "正在读取商品信息与搜索条件");
                sendAnalysisStatus(emitter, "evidence", "正在检索商品证据与平台价格");
                ProductAnalyzeVO result = productAnalysisService.analyzeProduct(
                        request.getProductId(), userId, request.getQueryId());
                sendAnalysisStatus(emitter, "scoring", "正在计算理购值与风险结论");
                emitter.send(SseEmitter.event()
                        .name("result")
                        .data(Result.success(result), MediaType.APPLICATION_JSON));
                emitter.send(SseEmitter.event().name("done").data(Map.of("complete", true)));
                emitter.complete();
                log.info("商品分析 SSE 完成: userId={}, productId={}, ligouValue={}",
                        userId, request.getProductId(), result.getLigouValue());
            } catch (Exception error) {
                log.error("商品分析 SSE 失败: productId={}", request.getProductId(), error);
                sendAnalysisError(emitter, 500, "商品分析服务调用失败，请稍后再试");
            }
        });
        return emitter;
    }

    private void sendAnalysisStatus(SseEmitter emitter, String stage, String message) {
        try {
            emitter.send(SseEmitter.event().name("status").data(Map.of(
                    "stage", stage,
                    "message", message
            )));
        } catch (Exception error) {
            throw new IllegalStateException("分析 SSE 推送失败", error);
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
            emitter.complete();
        }
    }
}

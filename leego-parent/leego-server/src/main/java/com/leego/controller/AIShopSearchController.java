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
import org.springframework.web.bind.annotation.*;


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
     * @param userId 用户ID（从JWT Token中提取，可为null）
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
     * AI深度决策分析（兼容旧接口）
     * TODO P2 阶段改为真正的 SSE 流式输出
     */
    @PostMapping(value = "/analyze")
    public Result<ProductAnalyzeVO> analyze(
            @Valid @RequestBody ProductAnalyzeRequest request,
            HttpServletRequest httpRequest) {
        return analyzeSync(request, httpRequest);
    }
}

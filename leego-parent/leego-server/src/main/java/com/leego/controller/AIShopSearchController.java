package com.leego.controller;

import com.leego.dto.AISearchRequest;
import com.leego.dto.ProductAnalyzeRequest;
import com.leego.records.AISearchResult;
import com.leego.records.ProductAnalyzeVO;
import com.leego.result.Result;
import com.leego.service.AIShopSearchService;
import com.leego.service.ProductAnalysisService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;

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
     * @param request 搜索请求（JSON格式）
     * @return 商品推荐结果
     */
    @PostMapping("/search")
    public Result<AISearchResult> search(@Valid @RequestBody AISearchRequest request) {
        try {
            log.info("收到AI智能搜索请求: userId={}, keyword={}, budget={}, gender={}",
                    request.getUserId(), request.getKeyword(), request.getBudget(), request.getGender());

            // 参数校验
            if (request.getUserId() == null || request.getUserId().trim().isEmpty()) {
                return Result.error("用户ID不能为空");
            }
            
            // 如果既没有关键词也没有图片，返回错误
            if (request.getKeyword() == null || request.getKeyword().trim().isEmpty()) {
                return Result.error("请提供搜索关键词");
            }

            // 执行搜索
            AISearchResult result = aiShopSearchService.search(request);

            log.info("AI智能搜索成功: userId={}, 返回{}个商品", request.getUserId(), 
                    result.list() != null ? result.list().size() : 0);
            return Result.success(result);

        } catch (Exception e) {
            log.error("AI智能搜索失败: {}", e.getMessage(), e);
            return Result.error("AI服务调用超时，请稍后再试");
        }
    }
    
    /**
     * AI深度决策分析（非流式）
     * 等待AI完全生成后，一次性返回完整结果
     * 
     * @param request 分析请求（包含用户信息和待分析商品列表）
     * @return 商品深度分析结果列表
     */
    @PostMapping("/analyze/sync")
    public Result<List<ProductAnalyzeVO>> analyzeSync(@Valid @RequestBody ProductAnalyzeRequest request) {
        try {
            log.info("收到AI深度决策分析(非流式)请求: userId={}, 预算={}, 性别={}, 商品数量={}",
                    request.getUserId(), request.getBudget(), request.getGender(), 
                    request.getList() != null ? request.getList().size() : 0);

            // 参数校验
            if (request.getUserId() == null || request.getUserId().trim().isEmpty()) {
                return Result.error("用户ID不能为空");
            }
            
            if (request.getList() == null || request.getList().isEmpty()) {
                return Result.error("商品列表不能为空");
            }

            // 执行AI非流式分析
            List<ProductAnalyzeVO> results = productAnalysisService.analyzeProductsSync(request);

            log.info("AI深度决策分析(非流式)成功: userId={}, 返回{}个商品分析结果", 
                    request.getUserId(), results.size());
            return Result.success(results);

        } catch (Exception e) {
            log.error("AI深度决策分析(非流式)失败: {}", e.getMessage(), e);
            return Result.error("AI分析服务调用失败，请稍后再试");
        }
    }
    
    /**
     * AI深度决策分析（流式输出）
     * 实时返回AI分析过程，提供更好的用户体验
     * 
     * @param request 分析请求（包含用户信息和待分析商品列表）
     * @return SSE流式响应
     */
    @PostMapping(value = "/analyze")
    public Flux<ServerSentEvent<String>> analyze(@Valid @RequestBody ProductAnalyzeRequest request) {
        try {
            log.info("收到AI深度决策分析(流式)请求: userId={}, 预算={}, 性别={}, 商品数量={}",
                    request.getUserId(), request.getBudget(), request.getGender(), 
                    request.getList() != null ? request.getList().size() : 0);

            // 参数校验
            if (request.getUserId() == null || request.getUserId().trim().isEmpty()) {
                return Flux.error(new IllegalArgumentException("用户ID不能为空"));
            }
            
            if (request.getList() == null || request.getList().isEmpty()) {
                return Flux.error(new IllegalArgumentException("商品列表不能为空"));
            }

            // 执行AI流式分析
            return productAnalysisService.analyzeProducts(request);

        } catch (Exception e) {
            log.error("AI深度决策分析(流式)初始化失败: {}", e.getMessage(), e);
            return Flux.error(new RuntimeException("AI流式分析服务初始化失败", e));
        }
    }
}

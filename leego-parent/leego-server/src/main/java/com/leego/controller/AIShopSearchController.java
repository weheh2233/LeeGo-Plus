package com.leego.controller;

import com.leego.dto.AISearchRequest;
import com.leego.records.AISearchResult;
import com.leego.result.Result;
import com.leego.service.AIShopSearchService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI智能导购搜索控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/product")
public class AIShopSearchController {

    @Autowired
    private AIShopSearchService aiShopSearchService;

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
}

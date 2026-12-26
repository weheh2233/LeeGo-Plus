package com.leego.service;

import com.leego.records.ProductAnalyzeVO;

import java.util.List;

/**
 * AI深度决策分析服务接口（重构版）
 *
 * 安全设计：
 * - 只接收 productId，从 MySQL 查询商品事实
 * - userId 从 JWT Token 中获取
 */
public interface ProductAnalysisService {

    /**
     * 对单个商品进行AI深度决策分析
     *
     * @param productId 商品ID（必需）
     * @param userId 用户ID（从JWT获取，必需）
     * @param queryId 关联的搜索ID（必需）
     * @param budget 本次分析预算；为空时使用搜索记录中的预算
     * @return 商品分析结果
     */
    ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId, Double budget);

    default ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId) {
        return analyzeProduct(productId, userId, queryId, null);
    }

    /** 只读取指定用户已有的分析快照，不启动模型或创建新分析。 */
    ProductAnalyzeVO getExistingAnalysis(String analysisId, Long userId);

    /**
     * 批量分析商品
     *
     * @param productIds 商品ID列表
     * @param userId 用户ID
     * @param queryId 关联的搜索ID
     * @return 商品分析结果列表
     */
    List<ProductAnalyzeVO> analyzeBatchProducts(List<Long> productIds, Long userId, String queryId);
}

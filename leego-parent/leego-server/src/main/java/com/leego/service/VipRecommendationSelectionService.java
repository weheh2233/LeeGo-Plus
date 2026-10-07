package com.leego.service;

import com.leego.records.ProductAnalyzeVO;

/** 将用户明确选择的一张 VIP 候选卡片纳入标准商品分析闭环。 */
public interface VipRecommendationSelectionService {

    /**
     * 用户点击候选卡片后，校验卡片归属、创建新的搜索上下文，并只分析被选择的单个商品。
     */
    ProductAnalyzeVO analyzeRecommendedProduct(Long userId, String sessionId, Long productId);
}

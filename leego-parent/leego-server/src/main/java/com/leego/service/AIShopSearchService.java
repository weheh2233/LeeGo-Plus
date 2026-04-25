package com.leego.service;

import com.leego.dto.AISearchRequest;
import com.leego.records.AISearchResult;

/**
 * AI智能导购搜索服务接口
 */
public interface AIShopSearchService {
    
    /**
     * AI智能商品搜索与推荐
     * @param request 搜索请求
     * @return 分类后的商品推荐结果
     */
    AISearchResult search(AISearchRequest request);
}

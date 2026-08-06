package com.leego.service;

import com.leego.dto.AISearchRequest;
import com.leego.records.AISearchResult;

public interface AIShopSearchService {

    /**
     * 商品混合检索
     * @param request 搜索请求（keyword + budget + pageNum + pageSize）
     * @param userId JWT 中提取的用户 ID
     * @return 搜索结果（含 queryId、productId、matchReasons 和分页状态）
     */
    AISearchResult search(AISearchRequest request, Long userId);

    /**
     * 触发向量索引重建（管理端点，需鉴权）
     */
    void rebuildVectorIndex();
}

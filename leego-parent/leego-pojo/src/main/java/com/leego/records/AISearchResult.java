package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * AI商品搜索结果Record - 用于 /api/v1/product/search 接口响应
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AISearchResult(
        /**
         * 本次查询ID（形如 q_xxx），供后续深度分析接口关联查询上下文
         */
        String queryId,

        /**
         * 商品推荐列表
         */
        List<ProductInfo> list,

        /**
         * 当前结果页码，从 1 开始
         */
        int pageNum,

        /**
         * 当前批次大小
         */
        int pageSize,

        /**
         * 当前查询可用的商品总数
         */
        int total,

        /**
         * 是否还有下一批商品
         */
        boolean hasMore
) {
    /**
     * 保留旧构造方式，确保非分页调用方仍可编译。
     */
    public AISearchResult(String queryId, List<ProductInfo> list) {
        this(queryId, list, 1, list == null ? 0 : list.size(),
                list == null ? 0 : list.size(), false);
    }
}

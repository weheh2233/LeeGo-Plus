package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * AI商品搜索结果Record - 用于 /api/v1/product/search 接口响应
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AISearchResult(
        /**
         * 商品推荐列表
         */
        List<ProductInfo> list
) {
}

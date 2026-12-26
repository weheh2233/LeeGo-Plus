package com.leego.service;

import com.leego.records.ProductInfo;

import java.util.List;

/**
 * 无搜索会话副作用的商品候选服务。
 *
 * <p>该服务只负责规范化查询、关键词/向量召回、RRF 融合、业务重排和商品事实回查。
 * 它不创建 {@code queryId}，不写用户搜索历史，也不增加商品搜索次数，因此可以同时
 * 被首页搜索和 VIP 推荐 Tool 使用。</p>
 */
public interface ProductCandidateSearchService {

    /**
     * 规范化商品检索文本。
     *
     * @param query 原始查询文本
     * @return 可用于召回和业务匹配的规范化查询，空输入返回空字符串
     */
    String normalizeQuery(String query);

    /**
     * 生成完整的候选商品排序 ID 列表。
     *
     * @param normalizedQuery 已规范化的查询文本
     * @param budget 可选预算
     * @param minimumCandidates 无词法命中时的最低候选数量
     * @param traceId 链路日志标识
     * @return 按候选相关性和业务规则排序的商品 ID
     */
    List<Long> rankCandidateProductIds(
            String normalizedQuery,
            Double budget,
            int minimumCandidates,
            String traceId
    );

    /**
     * 查询有限候选窗口的真实商品信息。
     *
     * <p>返回的名称、图片、平台报价等字段均来自 MySQL；本方法不会增加搜索次数。</p>
     *
     * @param normalizedQuery 已规范化的查询文本
     * @param budget 可选预算
     * @param limit 候选窗口大小
     * @param traceId 链路日志标识
     * @return 真实商品候选窗口
     */
    List<ProductInfo> findCandidates(
            String normalizedQuery,
            Double budget,
            int limit,
            String traceId
    );

    /**
     * 按既定商品 ID 顺序回查商品展示信息，不产生搜索计数副作用。
     */
    List<ProductInfo> hydrateProducts(List<Long> productIds, Double budget, String traceId);
}

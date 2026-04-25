package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * AI深度决策分析响应Record - 用于 /api/v1/product/analyze 接口响应
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductAnalyzeVO(
        /**
         * 商品名称
         */
        String productName,

        /**
         * 理购值（0-100，分数越高越推荐）
         */
        @JsonProperty("ligou_value")
        Integer ligouValue,

        /**
         * 理购等级（"推荐购买"、"需要注意"、"极不推荐"）
         */
        @JsonProperty("ligou_level")
        String ligouLevel,

        /**
         * 智商税分析及推荐理由（AI生成的深度评价）
         */
        String analysis,

        /**
         * 法律警示（仅当等级为"极不推荐"时返回）
         */
        @JsonProperty("legal_warning")
        LegalWarning legalWarning,

        /**
         * 文化底蕴（非必需，如非遗、品牌历史等）
         */
        @JsonProperty("cultural_heritage")
        String culturalHeritage,

        /**
         * 0成本替代方案（非必需，如"徒手深蹲"）
         */
        @JsonProperty("zero_cost_alternative")
        String zeroCostAlternative
) {
    /**
     * 法律警示信息Record
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LegalWarning(
            /**
             * 相关法律条文列表
             */
            List<LawInfo> laws
    ) {}

    /**
     * 法律条文信息Record
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LawInfo(
            /**
             * 法律名称
             */
            String name,

            /**
             * 具体条款内容
             */
            String article
    ) {}
}

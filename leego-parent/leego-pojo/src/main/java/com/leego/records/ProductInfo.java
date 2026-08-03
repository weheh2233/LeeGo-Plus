package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 商品信息Record - 用于AI商品搜索响应
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductInfo(
        /**
         * 商品ID（MySQL 主键，用于收藏、分析闭环，不再使用名称哈希）
         */
        Long productId,

        /**
         * 商品名称
         */
        String name,

        /**
         * 商品图片URL或Base64
         */
        String img,

        /**
         * 商品标签（如"预算内选择"、"略超预算"）
         */
        String tag,

        /**
         * 可解释匹配原因（如"跑鞋分类匹配"、"最低价在预算内"）
         */
        List<String> matchReasons,

        /**
         * 各平台商品信息列表
         */
        List<PlatformInfo> platforms
) {
    
    /**
     * 平台商品信息Record
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlatformInfo(
            /**
             * 平台名称（如：京东、天猫、拼多多）
             */
            String platform,
            
            /**
             * 官方店铺名称（如：京东自营、Nike官方旗舰店）
             */
            String shopName,
            
            /**
             * 商品价格
             */
            Double price,

            /**
             * 报价更新时间（ISO 字符串，价格为离线演示快照，非实时价格）
             */
            String updatedAt
    ) {}
}

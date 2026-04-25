package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 商品信息Record - 用于AI商品搜索响应
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductInfo(
        /**
         * 商品名称
         */
        String name,

        /**
         * 商品图片URL或Base64
         */
        String img,

        /**
         * 商品标签（如"性价比之选"、"当前热门选择"、"客户的选择"）
         */
        String tag,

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
            Double price
    ) {}
}

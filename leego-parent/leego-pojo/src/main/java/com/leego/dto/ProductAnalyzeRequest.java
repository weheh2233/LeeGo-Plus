package com.leego.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.util.List;

/**
 * AI深度决策分析请求DTO - 用于 /api/v1/product/analyze 接口请求
 */
@Data
public class ProductAnalyzeRequest {
    
    /**
     * 用户唯一标识
     */

    private String userId;
    
    /**
     * 用户预算
     */
    private Double budget;


    /**
     * 用户性别
     */
    private String gender;
    
    /**
     * 待分析的商品列表
     */

    private List<ProductItem> list;
    
    /**
     * 商品项
     */
    @Data
    public static class ProductItem {
        /**
         * 商品名称
         */

        private String name;

        /**
         * 价格与店铺信息列表
         */

        private List<PlatformInfo> platforms;
    }
    
    /**
     * 平台信息
     */
    @Data
    public static class PlatformInfo {
        /**
         * 平台名称
         */
        private String platform;
        
        /**
         * 店铺名称
         */
        private String shopName;
        
        /**
         * 商品价格
         */
        private Double price;
    }
}

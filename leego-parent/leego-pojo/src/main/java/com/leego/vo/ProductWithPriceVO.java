package com.leego.vo;

import lombok.Data;
import java.math.BigDecimal;

/**
 * 商品 + 平台价格组合 VO
 * 商品字段来自 product 表，价格字段来自 platform_price 表
 */
@Data
public class ProductWithPriceVO {
    // 商品字段
    private Long id;
    private String productCode;
    private String name;
    private String brand;
    private String category;
    private String mainImage;
    private String description;

    // 价格字段（来自 platform_price）
    private Integer platformId;
    private String platformName;
    private String shopName;      // 从 platform_price 取
    private BigDecimal price;
    private BigDecimal originalPrice;
    private String productUrl;
    private Integer isAvailable;
}

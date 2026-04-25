package com.leego.vo;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class ProductWithPriceVO {
    private Long id;
    private String productCode;
    private String name;
    private String shopName;
    private String mainImage;
    private String category;
    private String subCategory;
    private String brand;
    private String description;
    
    // 来自 platform_price 表
    private Integer platformId;
    private String platformName;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private String productUrl;
    private Integer isAvailable;
}

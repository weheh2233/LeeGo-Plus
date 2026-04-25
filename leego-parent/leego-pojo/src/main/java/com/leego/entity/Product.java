package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class Product implements Serializable {
    
    /** 商品ID */
    private Long id;
    
    /** 内部唯一编码 */
    private String productCode;
    
    /** 商品名称 */
    private String name;
    
    /** 店铺名称 */
    private String shopName;
    
    /** 主图URL */
    private String mainImage;
    
    /** 一级分类 */
    private String category;
    
    /** 二级分类 */
    private String subCategory;
    
    /** 品牌 */
    private String brand;
    
    /** 商品详情描述 */
    private String description;

    
    /** 被搜次数 */
    private Integer searchCount;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
    
    /** 更新时间 */
    private LocalDateTime updatedAt;
}

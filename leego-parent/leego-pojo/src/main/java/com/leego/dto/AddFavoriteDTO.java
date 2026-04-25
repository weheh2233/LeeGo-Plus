package com.leego.dto;


import lombok.Data;
//import jakarta.validation.constraints.NotBlank;
//import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 新增收藏请求DTO
 */
@Data
public class AddFavoriteDTO implements Serializable {

    /** 商品ID */
//    @NotNull(message = "商品ID不能为空")
    private Long productId;

    /** 商品名称 */
//    @NotBlank(message = "商品名称不能为空")
    private String productName;

    /** 商品价格 */
//    @NotNull(message = "商品价格不能为空")
    private BigDecimal productPrice;

    /** 商品图片URL */
//    @NotBlank(message = "商品图片不能为空")
    private String productImage;

    /** 用户ID（从Token解析后校验） */
//    @NotBlank(message = "用户ID不能为空")
    private String userId;
}

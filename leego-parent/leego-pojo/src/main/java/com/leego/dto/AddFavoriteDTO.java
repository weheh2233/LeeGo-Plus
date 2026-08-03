package com.leego.dto;

import lombok.Data;
import java.io.Serializable;

/**
 * 新增收藏请求DTO
 *
 * 安全设计：
 * - 只接收 productId
 * - userId 从 JWT Token 中提取
 * - 商品名称、价格、图片等信息由后端从 MySQL 查询生成可信快照
 */
@Data
public class AddFavoriteDTO implements Serializable {

    /**
     * 商品ID（必需）
     * 后端根据此ID生成收藏快照
     */
    private Long productId;
}

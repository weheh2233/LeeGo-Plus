package com.leego.vo;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 浏览历史（搜索记录）响应VO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseHistoryIdVO implements Serializable {

    /** 搜索记录ID */
    private Long id;

    /** 用户ID */
    private String userId;

    /** 搜索关键词 */
    private String msg;

    /** 搜索结果的商品ID列表（JSON字符串） */
    private String resultProductIds;

    /** 搜索时间 */
    private LocalDateTime viewedAt;
}

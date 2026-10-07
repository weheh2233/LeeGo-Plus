package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class UserSearchRecord implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 用户ID */
    private Long userId;

    /** 本次搜索的查询ID(q_xxx),供分析接口引用 */
    private String queryId;

    /** 搜索关键词(规范化后) */
    private String keyword;

    /** 用户预算(可为空) */
    private Double budget;

    /** 返回的商品数量 */
    private Integer resultCount;

    /** 返回的商品ID列表(逗号分隔或JSON) */
    private String resultProductIds;

    /** 检索索引版本 */
    private String indexVersion;

    /** 业务重排版本 */
    private String rankerVersion;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近活跃时间：搜索创建、追问完成等会刷新，用于历史列表排序 */
    private LocalDateTime lastActiveAt;
}

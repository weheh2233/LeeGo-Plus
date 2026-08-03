package com.leego.entity;

import lombok.Data;
import java.io.Serializable;

@Data
public class Platform implements Serializable {
    
    /** 平台ID */
    private Integer id;

    /** 平台代码 (jd/taobao/pdd/douyin) */
    private String code;

    /** 平台名称 */
    private String name;
    
    /** 平台Logo */
    private String logoUrl;
    
    /** 平台域名 */
    private String baseUrl;
    
    /** 是否启用: 0禁用, 1启用 */
    private Integer isActive;
}

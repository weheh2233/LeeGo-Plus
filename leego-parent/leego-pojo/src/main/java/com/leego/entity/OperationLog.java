package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class OperationLog implements Serializable {
    
    /** 主键ID */
    private Long id;
    
    /** 管理员ID */
    private Long adminId;
    
    /** 操作类型 */
    private String operationType;
    
    /** 操作描述 */
    private String operationDesc;
    
    /** 请求URL */
    private String requestUrl;
    
    /** 请求参数(JSON) */
    private String requestParams;
    
    /** IP地址 */
    private String ipAddress;
    
    /** 创建时间 */
    private LocalDateTime createdAt;
}

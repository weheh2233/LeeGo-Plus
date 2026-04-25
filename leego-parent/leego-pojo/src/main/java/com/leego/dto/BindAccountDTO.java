package com.leego.dto;


import lombok.Data;

/**
 * 绑定手机/邮箱请求DTO
 */
@Data
public class BindAccountDTO {
    /** 类型：1-手机 2-邮箱 */
    private Integer type;
    
    /** 手机号或邮箱地址 */
    private String value;
}

package com.leego.dto;

import lombok.Data;

/**
 * 发送短信验证码请求DTO
 */
@Data
public class SendSmsDTO {
    /** 手机号 */
    private String phone;

    /** 用途：2-登录/注册，3-重置密码 */
    private Integer type;

}

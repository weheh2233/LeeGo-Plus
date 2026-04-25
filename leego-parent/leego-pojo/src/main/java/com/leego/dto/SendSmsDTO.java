package com.leego.dto;

import lombok.Data;

/**
 * 发送短信验证码请求DTO
 */
@Data
public class SendSmsDTO {
    /** 手机号 */
    private String phone;

}

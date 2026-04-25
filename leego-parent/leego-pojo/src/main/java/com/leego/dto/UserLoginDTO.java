package com.leego.dto;

import lombok.Data;

@Data
public class UserLoginDTO {
    
    private Integer loginType;
    
    private String account;
    
    private String password;
    
    private String smsCode;
}

package com.leego.dto;


import lombok.Data;

@Data
public class ResetPasswordDTO {
    
    private String phone;
    
    private String smsCode;
    
    private String newPassword;
}

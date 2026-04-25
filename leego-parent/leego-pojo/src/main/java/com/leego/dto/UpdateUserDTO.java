package com.leego.dto;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateUserDTO { // 修改用户信息
    
    private String nickname;
    
    private String avatarUrl;  // 与前端保持一致
    
    private Integer gender;
    
    private String phone;      // 手机号
    
    private String email;      // 邮箱
}

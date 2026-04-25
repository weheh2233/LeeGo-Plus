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
    
    private String avatar;
    
    private Integer gender;
}

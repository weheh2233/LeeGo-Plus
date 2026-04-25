package com.leego.vo;



import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserInfoVO {
    
    private Long userId;
    
    private String username;
    
    private String phone;
    
    private String email;
    
    private String avatar;
    
    private Integer role;
    
    private Integer status;
    
    private LocalDateTime createdAt;

    private Integer gender;
}

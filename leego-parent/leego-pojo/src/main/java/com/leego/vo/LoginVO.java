package com.leego.vo;




import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginVO {
    
    private String accessToken;// token
    
    private String refreshToken;// refresh_token
    
    private Long expiresIn;// token过期时间
    
    private UserInfoVO userInfo;// 用户信息
}

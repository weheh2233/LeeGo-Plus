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

    private boolean passwordSet;// 是否已设置密码，false 时前端引导设置

    private UserInfoVO userInfo;// 用户信息
}

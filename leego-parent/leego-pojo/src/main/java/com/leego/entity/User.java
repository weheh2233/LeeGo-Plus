package com.leego.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class User implements Serializable {
    
    /** 用户ID */
    private Long id;
    
    /** 用户名 */
    private String username;
    
    /** 手机号 */
    private String phone;
    
    /** 邮箱 */
    private String email;
    
    /** 加密密码 */
    private String passwordHash;
    
    /** 头像链接 */
    private String avatarUrl;
    
    /** 角色: 0普通用户, 1管理员 */
    private Integer role;
    
    /** 账户状态: 0禁用, 1正常 */
    private Integer status;

    /** 性别: 0未知, 1男, 2女 */
    private Integer gender;

    /** 创建时间 */
    private LocalDateTime createdAt;
    
    /** 更新时间 */
    private LocalDateTime updatedAt;
}

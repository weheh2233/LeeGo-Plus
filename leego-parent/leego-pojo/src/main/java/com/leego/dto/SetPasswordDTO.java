package com.leego.dto;

import lombok.Data;

/**
 * 首次设置密码。只对还没有密码的账号生效。
 */
@Data
public class SetPasswordDTO {

    private String newPassword;

    private String confirmPassword;
}

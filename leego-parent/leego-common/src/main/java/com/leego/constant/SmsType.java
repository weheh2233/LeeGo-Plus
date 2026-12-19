package com.leego.constant;

import com.leego.exception.BusinessException;

/**
 * 验证码用途。前端登录页传 2、重置密码页传 3。
 */
public enum SmsType {

    LOGIN(2),
    RESET(3);

    private final int code;

    SmsType(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static SmsType fromCode(Integer code) {
        for (SmsType type : values()) {
            if (code != null && type.code == code) {
                return type;
            }
        }
        throw new BusinessException(400, "验证码类型不支持");
    }
}

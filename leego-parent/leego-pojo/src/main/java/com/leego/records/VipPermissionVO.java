package com.leego.records;

import java.time.LocalDateTime;

public record VipPermissionVO(
        boolean allowed,
        boolean admin,
        boolean vip,
        String reason,
        LocalDateTime expiresAt
) {
}

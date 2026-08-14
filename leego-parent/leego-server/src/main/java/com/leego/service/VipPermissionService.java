package com.leego.service;

import com.leego.records.VipPermissionVO;

public interface VipPermissionService {

    VipPermissionVO check(Long userId);

    void requireVip(Long userId);
}

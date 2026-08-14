package com.leego.service.impl;

import com.leego.entity.User;
import com.leego.entity.UserVip;
import com.leego.mapper.UserMapper;
import com.leego.mapper.UserVipMapper;
import com.leego.records.VipPermissionVO;
import com.leego.service.VipPermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class VipPermissionServiceImpl implements VipPermissionService {

    private static final int USER_STATUS_NORMAL = 1;
    private static final int USER_ROLE_ADMIN = 1;
    private static final int VIP_STATUS_ACTIVE = 1;

    private final UserMapper userMapper;
    private final UserVipMapper userVipMapper;

    //检查是否是会员/管理员，是否存在该用户
    @Override
    public VipPermissionVO check(Long userId) {
        if (userId == null) {
            return new VipPermissionVO(false, false, false, "请先登录", null);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            return new VipPermissionVO(false, false, false, "用户不存在", null);
        }
        if (!Integer.valueOf(USER_STATUS_NORMAL).equals(user.getStatus())) {
            return new VipPermissionVO(false, false, false, "账号已被禁用", null);
        }
        if (Integer.valueOf(USER_ROLE_ADMIN).equals(user.getRole())) {
            return new VipPermissionVO(true, true, false, "管理员已开通追问能力", null);
        }

        UserVip vip = userVipMapper.selectByUserId(userId);
        LocalDateTime now = LocalDateTime.now();
        boolean active = vip != null
                && Integer.valueOf(VIP_STATUS_ACTIVE).equals(vip.getStatus())
                && vip.getStartAt() != null
                && vip.getExpiresAt() != null
                && !vip.getStartAt().isAfter(now)
                && vip.getExpiresAt().isAfter(now);
        if (active) {
            return new VipPermissionVO(true, false, true, "VIP 有效", vip.getExpiresAt());
        }
        return new VipPermissionVO(false, false, false, "继续追问需要有效 VIP", vip == null ? null : vip.getExpiresAt());
    }

    @Override
    public void requireVip(Long userId) {
        VipPermissionVO permission = check(userId);
        if (!permission.allowed()) {
            throw new SecurityException(permission.reason());
        }
    }
}

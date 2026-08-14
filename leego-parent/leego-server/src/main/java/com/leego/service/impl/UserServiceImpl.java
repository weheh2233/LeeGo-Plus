package com.leego.service.impl;

import com.leego.constant.ResultCode;
import com.leego.dto.BindAccountDTO;
import com.leego.dto.ChangePasswordDTO;
import com.leego.dto.ResetPasswordDTO;
import com.leego.dto.SendSmsDTO;
import com.leego.dto.UpdateUserDTO;
import com.leego.dto.UserLoginDTO;
import com.leego.entity.User;
import com.leego.exception.BusinessException;
import com.leego.mapper.UserMapper;
import com.leego.properties.JwtProperties;
import com.leego.service.UserService;
import com.leego.utils.JwtUtil;
import com.leego.utils.SmsCodeUtil;
import com.leego.vo.LoginVO;
import com.leego.vo.RefreshTokenVO;
import com.leego.vo.SendSmsVO;
import com.leego.vo.UserInfoVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    
    private final UserMapper userMapper;
    private final JwtProperties jwtProperties;
    private final SmsCodeUtil smsCodeUtil;

    private static final String ACCOUNT_PASSWORD_ERROR = "账号或密码错误";
    private static final String SMS_CODE_ERROR = "验证码错误";
    private static final String TOKEN_INVALID_ERROR = "Token无效或已过期";
    private static final String PASSWORD_NOT_MATCH = "两次输入的密码不一致";
    private static final String OLD_PASSWORD_ERROR = "旧密码错误";
    private static final String PHONE_ALREADY_BOUND = "该手机号已被其他用户绑定";
    private static final String EMAIL_ALREADY_BOUND = "该邮箱已被其他用户绑定";

    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");
    
    /**
     * 登录
     */
    @Override
    public LoginVO login(UserLoginDTO loginDTO) {
        if (loginDTO.getLoginType() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        if (loginDTO.getLoginType() == 1) {
            return loginByPassword(loginDTO);
        } else if (loginDTO.getLoginType() == 2) {
            return loginBySmsCode(loginDTO);
        } else {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
    }
    /**
     * 登录-密码
     */
    private LoginVO loginByPassword(UserLoginDTO loginDTO) {
        if (loginDTO.getPassword() == null || loginDTO.getPassword().isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        User user = findUserByAccount(loginDTO.getAccount());
        
        if (user == null) {
            throw new BusinessException(400, ACCOUNT_PASSWORD_ERROR);
        }
        
        if (user.getStatus() == 0) {
            throw new BusinessException(403, "账号已被禁用");
        }
        
        String encryptedPassword = encryptPassword(loginDTO.getPassword());
        if (!encryptedPassword.equals(user.getPasswordHash())) {
            throw new BusinessException(400, ACCOUNT_PASSWORD_ERROR);
        }
        
        return generateLoginVO(user);
    }
    /**
     * 登录-短信验证码
     */
    private LoginVO loginBySmsCode(UserLoginDTO loginDTO) {
        if (loginDTO.getAccount() == null || !PHONE_PATTERN.matcher(loginDTO.getAccount()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        if (loginDTO.getSmsCode() == null || loginDTO.getSmsCode().isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        if (!smsCodeUtil.verifyCode(loginDTO.getAccount(), loginDTO.getSmsCode())) {
            throw new BusinessException(400, SMS_CODE_ERROR);
        }
        
        User user = userMapper.selectByPhone(loginDTO.getAccount());
        
        if (user == null) {
            user = autoRegisterByPhone(loginDTO.getAccount());
        }
        
        if (user.getStatus() == 0) {
            throw new BusinessException(403, "账号已被禁用");
        }
        
        return generateLoginVO(user);
    }
    /**
     * 自动注册方法
     */
    @Transactional(rollbackFor = Exception.class)
    public User autoRegisterByPhone(String phone) {
        User user = new User();
        user.setUsername("用户" + phone);
        user.setPhone(phone);
        // 设置默认密码为 123456（MD5加密）
        String defaultPassword = "123456";
        user.setPasswordHash(encryptPassword(defaultPassword));
        user.setRole(0);
        user.setStatus(1);
        
        userMapper.insert(user);
        
        log.info("自动注册新用户: phone={}, userId={}", phone, user.getId());
        
        return user;
    }
    /**
     * 发送短信验证码
     * 
     * @param sendSmsDTO 发送验证码请求参数（包含手机号）
     * @return 验证码响应（演示环境返回明文验证码）
     */
    @Override
    public SendSmsVO sendSms(SendSmsDTO sendSmsDTO) {
        // 校验手机号格式
        if (sendSmsDTO.getPhone() == null || !PHONE_PATTERN.matcher(sendSmsDTO.getPhone()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 生成并保存验证码
        String smsCode = smsCodeUtil.generateAndSaveCode(sendSmsDTO.getPhone());
        
        SendSmsVO vo = new SendSmsVO();
        vo.setSmsCode(smsCode);
        
        return vo;
    }
    


    /**
     * 根据账号查找用户
     */

    private User findUserByAccount(String account) {
        User user = userMapper.selectByUsername(account);
        if (user == null) {
            user = userMapper.selectByPhone(account);
        }
        if (user == null && account.contains("@")) {
            user = userMapper.selectByEmail(account);
        }
        return user;
    }
    /**
     * 加密密码方法
     */
    private String encryptPassword(String password) {
        return DigestUtils.md5DigestAsHex(password.getBytes(StandardCharsets.UTF_8));
    }
    /**
     * 生成登录VO方法
     */
    private LoginVO generateLoginVO(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", user.getId());
        claims.put("username", user.getUsername());
        
        String accessToken = JwtUtil.generateJWT(
            jwtProperties.getSecretKey(),
            jwtProperties.getTtl(),
            claims
        );
        
        Map<String, Object> refreshClaims = new HashMap<>();
        refreshClaims.put("userId", user.getId());
        refreshClaims.put("type", "refresh");
        
        String refreshToken = JwtUtil.generateJWT(
            jwtProperties.getSecretKey(),
            jwtProperties.getTtl() * 2,
            refreshClaims
        );
        
        UserInfoVO userInfoVO = UserInfoVO.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .phone(user.getPhone())
                .email(user.getEmail())
                .avatar(user.getAvatarUrl())
                .gender(user.getGender())
                .role(user.getRole())
                .status(user.getStatus())
                .createdAt(user.getCreatedAt())

                .build();
        
        LoginVO loginVO = new LoginVO();
        loginVO.setAccessToken(accessToken);
        loginVO.setRefreshToken(refreshToken);
        loginVO.setExpiresIn(jwtProperties.getTtl() / 1000);
        loginVO.setUserInfo(userInfoVO);
        
        return loginVO;
    }


/**
 * 刷新token
 */

    @Override
    public RefreshTokenVO refreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        try {
            var claims = JwtUtil.parseJWT(jwtProperties.getSecretKey(), refreshToken);
            
            Object typeClaim = claims.get("type");
            if (typeClaim == null || !"refresh".equals(typeClaim.toString())) {
                throw new BusinessException(401, TOKEN_INVALID_ERROR);
            }
            
            Long userId = Long.valueOf(claims.get("userId").toString());
            
            User user = userMapper.selectById(userId);
            if (user == null) {
                throw new BusinessException(401, "用户不存在");
            }
            
            if (user.getStatus() == 0) {
                throw new BusinessException(403, "账号已被禁用");
            }
            
            Map<String, Object> newClaims = new HashMap<>();
            newClaims.put("userId", userId);
            newClaims.put("username", user.getUsername());
            
            String newAccessToken = JwtUtil.generateJWT(
                jwtProperties.getSecretKey(),
                jwtProperties.getTtl(),
                newClaims
            );
            
            return RefreshTokenVO.builder()
                    .accessToken(newAccessToken)
                    .expiresIn(jwtProperties.getTtl() / 1000)
                    .build();
                    
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("刷新Token失败", e);
            throw new BusinessException(401, TOKEN_INVALID_ERROR);
        }
    }
    
    
    @Override
    public void logout(Long userId) {
        log.info("用户登出: userId={}", userId);
    }
    
    @Override
    public UserInfoVO getUserProfile(Long userId) {
        if (userId == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
        
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        
        log.info("📋 获取用户信息: userId={}, gender={}", userId, user.getGender());
        
        return UserInfoVO.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .phone(maskPhone(user.getPhone()))
                .email(maskEmail(user.getEmail()))
                .avatar(user.getAvatarUrl())
                .gender(user.getGender())
                .role(user.getRole())
                .status(user.getStatus())
                .createdAt(user.getCreatedAt())
                .build();
    }
    
    /**
     * 修改个人信息（支持昵称、头像、性别、手机号、邮箱）
     * 
     * @param userId 用户ID
     * @param updateDTO 更新参数（nickname、avatarUrl、gender、phone、email）
     */
    @Override
    public void updateUserProfile(Long userId, UpdateUserDTO updateDTO) {
        if (userId == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        log.info("📝 开始更新用户信息: userId={}, updateDTO={}", userId, updateDTO);

        boolean hasUpdate = false;

        // 更新昵称
        if (updateDTO.getNickname() != null && !updateDTO.getNickname().isEmpty()) {
            log.info("✏️ 更新昵称: {} -> {}", user.getUsername(), updateDTO.getNickname());
            user.setUsername(updateDTO.getNickname());
            hasUpdate = true;
        }

        // 更新头像
        if (updateDTO.getAvatarUrl() != null && !updateDTO.getAvatarUrl().isEmpty()) {
            log.info("✏️ 更新头像: {} -> {}", user.getAvatarUrl(), updateDTO.getAvatarUrl());
            user.setAvatarUrl(updateDTO.getAvatarUrl());
            hasUpdate = true;
        }

        // 更新性别
        if (updateDTO.getGender() != null) {
            log.info("✏️ 更新性别: {} -> {}", user.getGender(), updateDTO.getGender());
            user.setGender(updateDTO.getGender());
            hasUpdate = true;
        }

        // 更新手机号
        if (updateDTO.getPhone() != null && !updateDTO.getPhone().isEmpty()) {
            // 检查手机号是否已被其他用户绑定
            User existUser = userMapper.selectByPhone(updateDTO.getPhone());
            if (existUser != null && !existUser.getId().equals(userId)) {
                throw new BusinessException(400, PHONE_ALREADY_BOUND);
            }
            
            log.info("✏️ 更新手机号: {} -> {}", user.getPhone(), updateDTO.getPhone());
            user.setPhone(updateDTO.getPhone());
            hasUpdate = true;
        }

        // 更新邮箱
        if (updateDTO.getEmail() != null && !updateDTO.getEmail().isEmpty()) {
            // 检查邮箱是否已被其他用户绑定
            User existUser = userMapper.selectByEmail(updateDTO.getEmail());
            if (existUser != null && !existUser.getId().equals(userId)) {
                throw new BusinessException(400, EMAIL_ALREADY_BOUND);
            }
            
            log.info("✏️ 更新邮箱: {} -> {}", user.getEmail(), updateDTO.getEmail());
            user.setEmail(updateDTO.getEmail());
            hasUpdate = true;
        }

        if (hasUpdate) {
            log.info("💾 执行数据库更新: userId={}", userId);
            int rows = userMapper.updateById(user);
            log.info("✅ 数据库更新完成: userId={}, affectedRows={}", userId, rows);
        } else {
            log.warn("⚠️ 没有字段需要更新: userId={}", userId);
        }
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        //
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        
        String[] parts = email.split("@");
        String username = parts[0];
        String domain = parts[1];
        
        if (username.length() <= 6) {
            return username + "@" + domain;
        }
        
        int keepEnd = username.length() - 3;
        return username.substring(0, 3) + "****" + username.substring(keepEnd) + "@" + domain;
    }

    /**
     * 修改密码
     * 
     * @param userId 用户ID
     * @param changePasswordDTO 修改密码请求参数（包含旧密码、新密码、确认密码）
     */
    @Override
    public void changePassword(Long userId, ChangePasswordDTO changePasswordDTO) {
        // 校验用户ID
        if (userId == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 校验必填参数
        if (changePasswordDTO.getOldPassword() == null || changePasswordDTO.getNewPassword() == null
                || changePasswordDTO.getConfirmPassword() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 校验两次输入的新密码是否一致
        if (!changePasswordDTO.getNewPassword().equals(changePasswordDTO.getConfirmPassword())) {
            throw new BusinessException(400, PASSWORD_NOT_MATCH);
        }

        // 查询用户信息
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        // 验证旧密码是否正确
        String encryptedOldPassword = encryptPassword(changePasswordDTO.getOldPassword());
        if (!encryptedOldPassword.equals(user.getPasswordHash())) {
            throw new BusinessException(400, OLD_PASSWORD_ERROR);
        }

        // 加密新密码并更新
        String encryptedNewPassword = encryptPassword(changePasswordDTO.getNewPassword());
        user.setPasswordHash(encryptedNewPassword);
        userMapper.updateById(user);

        log.info("用户修改密码成功: userId={}", userId);
    }

    /**
     * 重置密码（通过手机号和验证码）
     * 
     * @param resetPasswordDTO 重置密码请求参数（包含手机号、短信验证码、新密码）
     */
    @Override
    public void resetPassword(ResetPasswordDTO resetPasswordDTO) {
        // 校验手机号格式
        if (resetPasswordDTO.getPhone() == null || !PHONE_PATTERN.matcher(resetPasswordDTO.getPhone()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 校验必填参数
        if (resetPasswordDTO.getSmsCode() == null || resetPasswordDTO.getNewPassword() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 验证短信验证码
        if (!smsCodeUtil.verifyCode(resetPasswordDTO.getPhone(), resetPasswordDTO.getSmsCode())) {
            throw new BusinessException(400, SMS_CODE_ERROR);
        }

        // 查询用户信息
        User user = userMapper.selectByPhone(resetPasswordDTO.getPhone());
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        // 加密新密码并更新
        String encryptedPassword = encryptPassword(resetPasswordDTO.getNewPassword());
        user.setPasswordHash(encryptedPassword);
        userMapper.updateById(user);

        log.info("用户重置密码成功: phone={}", resetPasswordDTO.getPhone());
    }

    /**
     * 绑定手机或邮箱
     * 
     * @param userId 用户ID
     * @param bindAccountDTO 绑定请求参数（type: 1-手机 2-邮箱, value: 手机号/邮箱）
     */
    @Override
    public void bindAccount(Long userId, BindAccountDTO bindAccountDTO) {
        // 校验必填参数
        if (userId == null || bindAccountDTO.getType() == null || bindAccountDTO.getValue() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 查询用户信息
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        // 根据类型绑定手机或邮箱
        if (bindAccountDTO.getType() == 1) {
            bindPhone(userId, bindAccountDTO.getValue(), user);
        } else if (bindAccountDTO.getType() == 2) {
            bindEmail(userId, bindAccountDTO.getValue(), user);
        } else {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }
    }

    /**
     * 绑定手机号
     * 
     * @param userId 用户ID
     * @param phone 手机号
     * @param user 用户对象
     */
    private void bindPhone(Long userId, String phone, User user) {
        // 校验手机号格式
        if (!PHONE_PATTERN.matcher(phone).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 检查手机号是否已被其他用户绑定
        User existUser = userMapper.selectByPhone(phone);
        if (existUser != null && !existUser.getId().equals(userId)) {
            throw new BusinessException(400, PHONE_ALREADY_BOUND);
        }

        // 更新用户手机号
        user.setPhone(phone);
        userMapper.updateById(user);

        log.info("用户绑定手机号成功: userId={}, phone={}", userId, phone);
    }
    

    /**
     * 绑定邮箱
     * 
     * @param userId 用户ID
     * @param email 邮箱地址
     * @param user 用户对象
     */
    private void bindEmail(Long userId, String email, User user) {
        // 校验邮箱格式
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 检查邮箱是否已被其他用户绑定
        User existUser = userMapper.selectByEmail(email);
        if (existUser != null && !existUser.getId().equals(userId)) {
            throw new BusinessException(400, EMAIL_ALREADY_BOUND);
        }

        // 更新用户邮箱
        user.setEmail(email);
        userMapper.updateById(user);

        log.info("用户绑定邮箱成功: userId={}, email={}", userId, email);
    }

    /**
     * 注销账号（物理删除）
     * 
     * @param userId 用户ID
     * @param password 密码（用于身份确认）
     */
    @Override
    public void deleteAccount(Long userId, String password) {
        // 校验必填参数
        if (userId == null || password == null || password.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST);
        }

        // 查询用户信息
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        // 验证密码确认身份
        String encryptedPassword = encryptPassword(password);
        if (!encryptedPassword.equals(user.getPasswordHash())) {
            throw new BusinessException(400, ACCOUNT_PASSWORD_ERROR);
        }

        // 物理删除用户数据
        userMapper.deleteById(userId);

        log.info("用户注销账号成功: userId={}", userId);
    }
}

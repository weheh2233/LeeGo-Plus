package com.leego.controller;


import com.leego.dto.BindAccountDTO;
import com.leego.dto.ChangePasswordDTO;
import com.leego.dto.ResetPasswordDTO;
import com.leego.dto.*;
import com.leego.result.Result;
import com.leego.service.UserService;
import com.leego.utils.ClientIp;
import com.leego.vo.LoginVO;
import com.leego.vo.RefreshTokenVO;
import com.leego.vo.UserInfoVO;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserController {
    
    private final UserService userService;

    /**
     * 用户登录
     */
    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody UserLoginDTO loginDTO, HttpServletRequest request) {
        LoginVO vo = userService.login(loginDTO, ClientIp.of(request));
        return Result.success("登录成功", vo);
    }
    
    /**
     * 发送短信验证码
     */
    @PostMapping("/sms/send")
    public Result<Void> sendSms(@RequestBody SendSmsDTO sendSmsDTO) {
        userService.sendSms(sendSmsDTO);
        return Result.success("验证码已发送", null);
    }
    
    /**
     * 刷新Token
     */
    @PostMapping("/refresh")
    public Result<RefreshTokenVO> refreshToken(@RequestBody Map<String, String> request) {
        String refreshToken = request.get("refreshToken");
        RefreshTokenVO vo = userService.refreshToken(refreshToken);
        return Result.success("刷新成功", vo);
    }
    
    /**
     * 用户登出
     */
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        userService.logout(userId);
        return Result.success("登出成功", null);
    }
    
    /**
     * 获取个人信息
     */
    @GetMapping("/profile")
    public Result<UserInfoVO> getProfile(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        UserInfoVO vo = userService.getUserProfile(userId);
        return Result.success(vo);
    }
    
    /**
     * 修改个人信息
     */
    @PutMapping("/profile")
    public Result<Void> updateProfile(HttpServletRequest request, @RequestBody UpdateUserDTO updateDTO) {
        Long userId = (Long) request.getAttribute("userId");
        userService.updateUserProfile(userId, updateDTO);
        return Result.success("修改成功", null);
    }
    
    /**
     * 修改密码
     */
    @PutMapping("/password")
    public Result<Void> changePassword(HttpServletRequest request, @RequestBody ChangePasswordDTO changePasswordDTO) {
        Long userId = (Long) request.getAttribute("userId");
        userService.changePassword(userId, changePasswordDTO);
        return Result.success("密码修改成功", null);
    }

    /**
     * 首次设置密码。短信注册的账号拿到 Token 后调用，不校验旧密码。
     */
    @PostMapping("/password/init")
    public Result<Void> initPassword(HttpServletRequest request, @RequestBody SetPasswordDTO setPasswordDTO) {
        Long userId = (Long) request.getAttribute("userId");
        userService.initPassword(userId, setPasswordDTO);
        return Result.success("密码设置成功", null);
    }
    
    /**
     * 重置密码
     */
    @PostMapping("/password/reset")
    public Result<Void> resetPassword(@RequestBody ResetPasswordDTO resetPasswordDTO) {
        userService.resetPassword(resetPasswordDTO);
        return Result.success("密码重置成功", null);
    }
    
    /**
     * 绑定手机/邮箱
     */
    @PutMapping("/bind")
    public Result<Void> bindAccount(HttpServletRequest request, @RequestBody BindAccountDTO bindAccountDTO) {
        Long userId = (Long) request.getAttribute("userId");
        userService.bindAccount(userId, bindAccountDTO);
        return Result.success("绑定成功", null);
    }
    
    /**
     * 注销账号
     */
    @DeleteMapping("/account")
    public Result<Void> deleteAccount(HttpServletRequest request, @RequestBody Map<String, String> requestMap) {
        Long userId = (Long) request.getAttribute("userId");
        String password = requestMap.get("password");
        userService.deleteAccount(userId, password);
        return Result.success("账号已注销", null);
    }
}

package com.leego.service;


import com.leego.dto.BindAccountDTO;
import com.leego.dto.ChangePasswordDTO;
import com.leego.dto.ResetPasswordDTO;
import com.leego.dto.SendSmsDTO;
import com.leego.dto.UpdateUserDTO;
import com.leego.dto.UserLoginDTO;
import com.leego.vo.LoginVO;
import com.leego.vo.RefreshTokenVO;
import com.leego.vo.SendSmsVO;
import com.leego.vo.UserInfoVO;

public interface UserService {
    
    LoginVO login(UserLoginDTO loginDTO);
    
    SendSmsVO sendSms(SendSmsDTO sendSmsDTO);

    RefreshTokenVO refreshToken(String refreshToken);

    void logout(Long userId);

    UserInfoVO getUserProfile(Long userId);

    void updateUserProfile(Long userId, UpdateUserDTO updateDTO);
    
    void changePassword(Long userId, ChangePasswordDTO changePasswordDTO);
    
    void resetPassword(ResetPasswordDTO resetPasswordDTO);
    
    void bindAccount(Long userId, BindAccountDTO bindAccountDTO);
    
    void deleteAccount(Long userId, String password);
}

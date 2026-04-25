// ============================================
// 表单验证工具
// ============================================
import { z } from 'zod';

// 登录表单验证
export const loginSchema = z.object({
  account: z.string().min(1, '请输入账号').min(4, '账号至少4个字符'),
  password: z.string().min(1, '请输入密码').min(6, '密码至少6个字符'),
});

// 注册表单验证
export const registerSchema = z.object({
  username: z
    .string()
    .min(1, '请输入用户名')
    .min(4, '用户名至少4个字符')
    .max(20, '用户名最多20个字符')
    .regex(/^[a-zA-Z0-9]+$/, '用户名只能包含字母和数字'),
  phone: z
    .string()
    .min(1, '请输入手机号')
    .regex(/^1[3-9]\d{9}$/, '请输入正确的手机号'),
  password: z
    .string()
    .min(1, '请输入密码')
    .min(8, '密码至少8个字符')
    .max(20, '密码最多20个字符')
    .regex(/^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d]+$/, '密码必须包含字母和数字'),
  confirmPassword: z.string().min(1, '请确认密码'),
  smsCode: z.string().min(1, '请输入验证码').length(6, '验证码为6位数字'),
}).refine((data) => data.password === data.confirmPassword, {
  message: '两次密码输入不一致',
  path: ['confirmPassword'],
});

// 发送验证码验证
export const smsSchema = z.object({
  phone: z
    .string()
    .min(1, '请输入手机号')
    .regex(/^1[3-9]\d{9}$/, '请输入正确的手机号'),
});

// 重置密码验证
export const resetPasswordSchema = z.object({
  phone: z
    .string()
    .min(1, '请输入手机号')
    .regex(/^1[3-9]\d{9}$/, '请输入正确的手机号'),
  smsCode: z.string().min(1, '请输入验证码').length(6, '验证码为6位数字'),
  newPassword: z
    .string()
    .min(1, '请输入新密码')
    .min(8, '密码至少8个字符')
    .max(20, '密码最多20个字符')
    .regex(/^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d]+$/, '密码必须包含字母和数字'),
  confirmPassword: z.string().min(1, '请确认新密码'),
}).refine((data) => data.newPassword === data.confirmPassword, {
  message: '两次密码输入不一致',
  path: ['confirmPassword'],
});

// 个人信息验证
export const profileSchema = z.object({
  username: z
    .string()
    .min(1, '请输入用户名')
    .min(4, '用户名至少4个字符')
    .max(20, '用户名最多20个字符'),
  email: z.string().email('请输入正确的邮箱').optional().or(z.literal('')),
});

// 搜索验证
export const searchSchema = z.object({
  keyword: z.string().optional(),
  image: z.string().optional(),
}).refine((data) => data.keyword || data.image, {
  message: '请输入关键词或上传图片',
});

// 反馈验证
export const feedbackSchema = z.object({
  type: z.enum(['suggestion', 'bug', 'other']),
  content: z
    .string()
    .min(1, '请输入反馈内容')
    .min(5, '反馈内容至少5个字符'),
});

// 修改密码验证
export const changePasswordSchema = z.object({
  oldPassword: z.string().min(1, '请输入原密码'),
  newPassword: z
    .string()
    .min(1, '请输入新密码')
    .min(8, '密码至少8个字符')
    .max(20, '密码最多20个字符')
    .regex(/^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d]+$/, '密码必须包含字母和数字'),
  confirmPassword: z.string().min(1, '请确认新密码'),
}).refine((data) => data.newPassword === data.confirmPassword, {
  message: '两次密码输入不一致',
  path: ['confirmPassword'],
});

// 类型推导
export type LoginFormData = z.infer<typeof loginSchema>;
export type RegisterFormData = z.infer<typeof registerSchema>;
export type ResetPasswordFormData = z.infer<typeof resetPasswordSchema>;
export type ChangePasswordFormData = z.infer<typeof changePasswordSchema>;
export type ProfileFormData = z.infer<typeof profileSchema>;
export type FeedbackFormData = z.infer<typeof feedbackSchema>;

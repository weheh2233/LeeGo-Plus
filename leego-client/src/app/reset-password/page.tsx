"use client";

import React, { useState } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Eye, EyeOff, Phone, MessageSquare, Lock, KeyRound } from "lucide-react";
import { sendSms, resetPassword } from "@/lib/api";
import { toast } from "sonner";

export default function ResetPasswordPage() {
  const router = useRouter();
  const [formData, setFormData] = useState({
    phone: "",
    smsCode: "",
    newPassword: "",
    confirmNewPassword: ""
  });
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [countdown, setCountdown] = useState(0);
  const [loading, setLoading] = useState(false);

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
  };

  const handleSendSms = async () => {
    if (!formData.phone) {
      toast.error("请输入手机号");
      return;
    }

    if (!/^1[3-9]\d{9}$/.test(formData.phone)) {
      toast.error("请输入正确的手机号");
      return;
    }

    setLoading(true);
    try {
      const response = await sendSms({ phone: formData.phone, type: 3 }); // 添加type参数
      
      if (response.code === 200) {
        toast.success("验证码已发送，请查看服务端日志（演示环境）");
        // 开始倒计时
        setCountdown(60);
        const timer = setInterval(() => {
          setCountdown(prev => {
            if (prev <= 1) {
              clearInterval(timer);
              return 0;
            }
            return prev - 1;
          });
        }, 1000);
      } else {
        toast.error(response.message || "验证码发送失败");
      }
    } catch (error) {
      console.error("发送验证码失败:", error);
      toast.error("验证码发送失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  const handleResetPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    
    if (!formData.phone) {
      toast.error("请输入手机号");
      return;
    }
    
    if (!/^1[3-9]\d{9}$/.test(formData.phone)) {
      toast.error("请输入正确的手机号");
      return;
    }
    
    if (!formData.smsCode) {
      toast.error("请输入验证码");
      return;
    }
    
    if (!formData.newPassword) {
      toast.error("请输入新密码");
      return;
    }
    
    if (formData.newPassword.length < 6) {
      toast.error("密码长度至少6位");
      return;
    }
    
    if (formData.newPassword !== formData.confirmNewPassword) {
      toast.error("两次输入的密码不一致");
      return;
    }

    setLoading(true);
    try {
      const response = await resetPassword({
        phone: formData.phone,
        smsCode: formData.smsCode,
        newPassword: formData.newPassword
      });
      
      if (response.code === 200) {
        toast.success("密码重置成功");
        setTimeout(() => {
          router.push("/login");
        }, 1500);
      } else {
        toast.error(response.message || "密码重置失败");
      }
    } catch (error) {
      console.error("密码重置失败:", error);
      toast.error("密码重置失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  return (
    <MainLayout>
      <div className="min-h-screen flex items-center justify-center px-4 py-12">
        <Card className="w-full max-w-md">
          <CardHeader className="text-center">
            <CardTitle className="text-2xl font-bold flex items-center justify-center gap-2">
              <KeyRound className="w-6 h-6" />
              重置密码
            </CardTitle>
            <CardDescription>通过手机号和验证码重置您的密码</CardDescription>
          </CardHeader>
          <form onSubmit={handleResetPassword}>
            <CardContent className="space-y-4">
              <div className="space-y-2">
                <Label htmlFor="phone">手机号</Label>
                <div className="relative">
                  <Phone className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                  <Input
                    id="phone"
                    name="phone"
                    type="tel"
                    placeholder="请输入手机号"
                    value={formData.phone}
                    onChange={handleInputChange}
                    className="pl-10"
                  />
                </div>
              </div>
              
              <div className="space-y-2">
                <Label htmlFor="smsCode">验证码</Label>
                <div className="flex gap-2">
                  <div className="relative flex-1">
                    <MessageSquare className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                    <Input
                      id="smsCode"
                      name="smsCode"
                      type="text"
                      placeholder="请输入验证码"
                      value={formData.smsCode}
                      onChange={handleInputChange}
                      className="pl-10"
                    />
                  </div>
                  <Button
                    type="button"
                    variant="outline"
                    disabled={countdown > 0 || loading}
                    onClick={handleSendSms}
                  >
                    {countdown > 0 ? `${countdown}s后重发` : "获取验证码"}
                  </Button>
                </div>
              </div>
              
              <div className="space-y-2">
                <Label htmlFor="newPassword">新密码</Label>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                  <Input
                    id="newPassword"
                    name="newPassword"
                    type={showPassword ? "text" : "password"}
                    placeholder="请输入新密码"
                    value={formData.newPassword}
                    onChange={handleInputChange}
                    className="pl-10 pr-10"
                  />
                  <button
                    type="button"
                    className="absolute right-3 top-1/2 -translate-y-1/2"
                    onClick={() => setShowPassword(!showPassword)}
                  >
                    {showPassword ? (
                      <EyeOff className="w-4 h-4 text-gray-400" />
                    ) : (
                      <Eye className="w-4 h-4 text-gray-400" />
                    )}
                  </button>
                </div>
              </div>
              
              <div className="space-y-2">
                <Label htmlFor="confirmNewPassword">确认新密码</Label>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                  <Input
                    id="confirmNewPassword"
                    name="confirmNewPassword"
                    type={showConfirmPassword ? "text" : "password"}
                    placeholder="请再次输入新密码"
                    value={formData.confirmNewPassword}
                    onChange={handleInputChange}
                    className="pl-10 pr-10"
                  />
                  <button
                    type="button"
                    className="absolute right-3 top-1/2 -translate-y-1/2"
                    onClick={() => setShowConfirmPassword(!showConfirmPassword)}
                  >
                    {showConfirmPassword ? (
                      <EyeOff className="w-4 h-4 text-gray-400" />
                    ) : (
                      <Eye className="w-4 h-4 text-gray-400" />
                    )}
                  </button>
                </div>
              </div>
            </CardContent>
            <CardFooter className="flex flex-col">
              <Button 
                className="w-full" 
                type="submit" 
                disabled={loading}
              >
                {loading ? (
                  <div className="flex items-center justify-center">
                    <KeyRound className="w-4 h-4 mr-2 animate-spin" />
                    重置中...
                  </div>
                ) : (
                  <div className="flex items-center justify-center">
                    <KeyRound className="w-4 h-4 mr-2" />
                    重置密码
                  </div>
                )}
              </Button>
              <Button 
                variant="link" 
                className="mt-4" 
                onClick={() => router.push("/login")}
              >
                返回登录
              </Button>
            </CardFooter>
          </form>
        </Card>
      </div>
    </MainLayout>
  );
}

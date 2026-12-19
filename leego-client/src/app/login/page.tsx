'use client';

import React, { Suspense, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Eye, EyeOff, Mail, Lock, User, Phone, MessageSquare, LogIn } from "lucide-react";
import { sendSms } from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import { RESULT_CODE } from '@/config/api';

export default function LoginPage() {
  return (
    <Suspense fallback={null}>
      <LoginPageContent />
    </Suspense>
  );
}

function LoginPageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { login: loginUser } = useAuth();
  // 只接受站内路径，避免 ?redirect=//evil.com 变成开放重定向
  const redirectParam = searchParams.get("redirect") || "/";
  const redirectTo = redirectParam.startsWith("/") && !redirectParam.startsWith("//")
    ? redirectParam
    : "/";
  const [activeTab, setActiveTab] = useState<"account" | "sms">("account");
  const [formData, setFormData] = useState({
    account: "",
    password: "",
    smsCode: ""
  });
  const [showPassword, setShowPassword] = useState(false);
  const [countdown, setCountdown] = useState(0);
  const [loading, setLoading] = useState(false);

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const { name, value } = e.target;
    setFormData(prev => ({ ...prev, [name]: value }));
  };

  const handleSendSms = async () => {
    if (!formData.account) {
      toast.error("请输入手机号");
      return;
    }

    if (!/^1[3-9]\d{9}$/.test(formData.account)) {
      toast.error("请输入正确的手机号");
      return;
    }

    setLoading(true);
    try {
      const response = await sendSms({ phone: formData.account, type: 2 }); // 添加type参数
      
      if (response.code === RESULT_CODE.SUCCESS) {
        // 验证码不返回前端，演示环境需从后端日志读取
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

  const handleLogin = async () => {
    if (!formData.account) {
      toast.error("请输入账号");
      return;
    }

    if (activeTab === "account" && !formData.password) {
      toast.error("请输入密码");
      return;
    }

    if (activeTab === "sms" && !formData.smsCode) {
      toast.error("请输入验证码");
      return;
    }

    setLoading(true);
    try {
      // 根据当前tab确定登录类型
      const loginType = activeTab === "account" ? 1 : 2; // 1-密码登录，2-验证码登录
      const passwordOrCode = activeTab === "account" ? formData.password : formData.smsCode;

      const result = await loginUser(formData.account, passwordOrCode, loginType);
      toast.success("登录成功");
      if (!result.passwordSet) {
        router.replace(`/set-password?redirect=${encodeURIComponent(redirectTo)}`);
        return;
      }
      router.replace(redirectTo);
    } catch (error: any) {
      console.error("登录失败:", error);
      toast.error(error.message || "登录失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  return (
    <MainLayout>
      <div className="min-h-screen flex items-center justify-center px-4 py-12">
        <Card className="w-full max-w-md">
          <CardHeader className="text-center">
            <CardTitle className="text-2xl font-bold">欢迎回来</CardTitle>
            <CardDescription>使用您的账号登录理购</CardDescription>
          </CardHeader>
          <CardContent>
            <Tabs value={activeTab} onValueChange={(v) => setActiveTab(v as "account" | "sms")}>
              <TabsList className="grid w-full grid-cols-2">
                <TabsTrigger value="account">账号密码登录</TabsTrigger>
                <TabsTrigger value="sms">短信验证码登录</TabsTrigger>
              </TabsList>
              
              <TabsContent value="account" className="space-y-4 pt-4">
                <div className="space-y-2">
                  <Label htmlFor="account">账号</Label>
                  <div className="relative">
                    <User className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                    <Input
                      id="account"
                      name="account"
                      type="text"
                      placeholder="请输入用户名/手机号/邮箱"
                      value={formData.account}
                      onChange={handleInputChange}
                      className="pl-10"
                    />
                  </div>
                </div>
                
                <div className="space-y-2">
                  <Label htmlFor="password">密码</Label>
                  <div className="relative">
                    <Lock className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                    <Input
                      id="password"
                      name="password"
                      type={showPassword ? "text" : "password"}
                      placeholder="请输入密码"
                      value={formData.password}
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
              </TabsContent>
              
              <TabsContent value="sms" className="space-y-4 pt-4">
                <div className="space-y-2">
                  <Label htmlFor="account">手机号</Label>
                  <div className="relative">
                    <Phone className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
                    <Input
                      id="account"
                      name="account"
                      type="tel"
                      placeholder="请输入手机号"
                      value={formData.account}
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
              </TabsContent>
            </Tabs>
            
            <Button
              className="w-full mt-6"
              onClick={handleLogin}
              disabled={loading}
            >
              {loading ? (
                <div className="flex items-center justify-center">
                  <LogIn className="w-4 h-4 mr-2 animate-spin" />
                  登录中...
                </div>
              ) : (
                <div className="flex items-center justify-center">
                  <LogIn className="w-4 h-4 mr-2" />
                  登录
                </div>
              )}
            </Button>
          </CardContent>
          <CardFooter className="justify-center text-center text-sm text-gray-500">
                    新手机号验证码登录会自动注册，注册后请设置密码
          </CardFooter>
        </Card>
      </div>
    </MainLayout>
  );
}

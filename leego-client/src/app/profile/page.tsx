"use client";

import React, { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Separator } from "@/components/ui/separator";
import { Badge } from "@/components/ui/badge";
import { 
  User, 
  Mail, 
  Phone, 
  Lock, 
  Heart, 
  History, 
  Settings, 
  Edit, 
  Save, 
  X,
  Upload
} from "lucide-react";
import { getProfile, updateProfile, updatePassword } from "@/lib/api";
import { UserInfo, UpdatePasswordRequest, UpdateProfileRequest } from '@/types/api';
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";

export default function ProfilePage() {
  const router = useRouter();
  const { user, updateUser, logout } = useAuth();
  const [userInfo, setUserInfo] = useState<UserInfo | null>(null);
  const [editingField, setEditingField] = useState<string | null>(null);
  const [tempValues, setTempValues] = useState<Partial<UserInfo>>({});
  const [passwordForm, setPasswordForm] = useState<UpdatePasswordRequest>({
    oldPassword: "",
    newPassword: "",
    confirmPassword: ""
  });
  const [loading, setLoading] = useState(false);

  // 添加头像上传处理函数
  const handleAvatarUpload = async (file: File) => {
    // 这里应该实现上传头像的逻辑
    // 使用 FileReader 将图片转换为 URL
    const reader = new FileReader();
    reader.onload = (e) => {
      const newAvatarUrl = e.target?.result as string;
      setTempValues({
        ...tempValues,
        avatarUrl: newAvatarUrl
      });
      
      // 调用 API 更新头像
      updateAvatar(newAvatarUrl);
    };
    reader.readAsDataURL(file);
  };

  const updateAvatar = async (avatarUrl: string) => {
    if (!userInfo) return;

    setLoading(true);
    try {
      const response = await updateProfile({
        avatarUrl: avatarUrl
      });

      if (response.code === 200) {
        toast.success("头像修改成功");
        // 创建新的用户信息对象，包含更新后的头像
        const updatedUserInfo = {
          ...userInfo,
          avatarUrl: avatarUrl
        };
        
        // 更新上下文中的用户信息
        updateUser(updatedUserInfo);
        setUserInfo(updatedUserInfo);
      } else {
        toast.error(response.message || "头像修改失败");
      }
    } catch (error) {
      console.error("头像修改失败:", error);
      toast.error("头像修改失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (user) {
      loadUserProfile();
    }
  }, [user]);

  const loadUserProfile = async () => {
    try {
      const response = await getProfile();
      if (response.code === 200) {
        setUserInfo(response.data);
        setTempValues(response.data);
      } else {
        toast.error(response.message || "获取用户信息失败");
      }
    } catch (error) {
      console.error("获取用户信息失败:", error);
      toast.error("获取用户信息失败，请稍后重试");
    }
  };

  const startEditing = (field: keyof UserInfo) => {
    setEditingField(field);
    setTempValues({
      [field]: userInfo?.[field]
    });
  };

  const cancelEditing = () => {
    setEditingField(null);
    setTempValues({});
  };

  const saveChanges = async () => {
    if (!userInfo) return;

    console.log('💾 开始保存修改');
    console.log('📋 tempValues:', tempValues);
    console.log('👤 userInfo:', userInfo);

    setLoading(true);
    try {
      // ✅ 构建请求数据，只包含有变化的字段
      const requestData: UpdateProfileRequest = {};
      
      if (tempValues.nickname !== undefined) {
        requestData.nickname = tempValues.nickname;
        console.log('✏️ 添加 nickname:', tempValues.nickname);
      }
      if (tempValues.avatarUrl !== undefined) {
        requestData.avatarUrl = tempValues.avatarUrl;
        console.log('✏️ 添加 avatarUrl:', tempValues.avatarUrl);
      }
      if (tempValues.gender !== undefined) {
        // ✅ 确保 gender 是数字类型
        const genderValue = typeof tempValues.gender === 'string' ? parseInt(tempValues.gender, 10) : tempValues.gender;
        requestData.gender = genderValue;
        console.log('✏️ 添加 gender:', genderValue, '(原始值:', tempValues.gender, ', 类型:', typeof tempValues.gender, ')');
      }
      if (tempValues.phone !== undefined) {
        requestData.phone = tempValues.phone;
        console.log('✏️ 添加 phone:', tempValues.phone);
      }
      if (tempValues.email !== undefined) {
        requestData.email = tempValues.email;
        console.log('✏️ 添加 email:', tempValues.email);
      }

      console.log('📤 最终发送的请求数据:', JSON.stringify(requestData, null, 2));
      
      const response = await updateProfile(requestData);

      console.log('📥 收到响应:', response);

      if (response.code === 200) {
        toast.success("修改成功");
        
        console.log('✅ 修改成功，重新加载用户信息...');
        
        // ✅ 重新从服务器加载最新的用户信息，确保数据同步
        await loadUserProfile();
        
        setEditingField(null);
        setTempValues({});
      } else {
        console.error('❌ 修改失败，响应码:', response.code, '消息:', response.message);
        toast.error(response.message || "修改失败");
      }
    } catch (error) {
      console.error("❌ 修改用户信息失败:", error);
      toast.error("修改失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  const handlePasswordChange = async (e: React.FormEvent) => {
    e.preventDefault();
    
    if (passwordForm.newPassword !== passwordForm.confirmPassword) {
      toast.error("两次输入的新密码不一致");
      return;
    }

    if (passwordForm.oldPassword === passwordForm.newPassword) {
      toast.error("新密码不能与旧密码相同");
      return;
    }

    setLoading(true);
    try {
      const response = await updatePassword(passwordForm);
      
      if (response.code === 200) {
        toast.success("密码修改成功");
        setPasswordForm({
          oldPassword: "",
          newPassword: "",
          confirmPassword: ""
        });
      } else {
        toast.error(response.message || "密码修改失败");
      }
    } catch (error) {
      console.error("密码修改失败:", error);
      toast.error("密码修改失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  const handleInputChange = (field: keyof UserInfo, value: string | number | null) => {
    console.log(`📝 字段 ${field} 的值变化:`, value, '类型:', typeof value);
    
    // ✅ 特殊处理 gender 字段，确保是数字类型
    if (field === 'gender' && typeof value === 'string') {
      value = parseInt(value, 10);
      console.log('🔄 gender 转换为数字:', value);
    }
    
    setTempValues({
      ...tempValues,
      [field]: value
    });
  };

  const handlePasswordFormChange = (field: keyof UpdatePasswordRequest, value: string) => {
    setPasswordForm({
      ...passwordForm,
      [field]: value
    });
  };

  if (!userInfo) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="max-w-4xl mx-auto">
            <div className="text-center py-12">
              <div className="mx-auto w-24 h-24 bg-gray-100 rounded-full flex items-center justify-center mb-4">
                <User className="w-12 h-12 text-gray-400" />
              </div>
              <h3 className="text-xl font-medium text-gray-900 mb-2">请先登录</h3>
              <p className="text-gray-600 mb-6">您需要登录才能查看个人资料</p>
              <Button onClick={() => router.push("/login")}>去登录</Button>
            </div>
          </div>
        </div>
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="max-w-4xl mx-auto">
          <div className="flex flex-col md:flex-row gap-8">
            {/* 左侧个人信息卡片 */}
            <div className="md:w-1/3">
              <Card>
                <CardHeader className="text-center pb-4">
                  <div className="flex justify-center">
                    <div className="relative">
                      <Avatar className="w-24 h-24">
                        {userInfo.avatarUrl ? (
                          <AvatarImage src={userInfo.avatarUrl} alt={userInfo.username} />
                        ) : (
                          <AvatarImage src="/placeholder-user.jpg" />
                        )}
                        <AvatarFallback>{userInfo.username?.charAt(0) || 'U'}</AvatarFallback>
                      </Avatar>
                      <Button
                        variant="outline"
                        size="icon"
                        className="absolute bottom-0 right-0 rounded-full w-8 h-8 bg-white border border-gray-200 shadow-sm"
                        onClick={() => document.getElementById('avatar-upload')?.click()}
                      >
                        <Upload className="w-4 h-4 text-gray-600" />
                      </Button>
                    </div>
                  </div>
                  <input
                    id="avatar-upload"
                    type="file"
                    className="hidden"
                    accept="image/*"
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      if (file) {
                        handleAvatarUpload(file);
                      }
                    }}
                  />
                  <CardTitle className="mt-4">{userInfo.username}</CardTitle>
                  <div className="flex justify-center mt-2">
                    <Badge variant="secondary">
                      {userInfo.role === 0 ? '普通用户' : userInfo.role === 1 ? 'VIP用户' : '管理员'}
                    </Badge>
                  </div>
                </CardHeader>
                <CardContent>
                  <div className="space-y-4">
                    <div className="flex items-center justify-between">
                      <span className="text-gray-600">用户ID</span>
                      <span className="font-medium">{userInfo.userId}</span>
                    </div>
                    <Separator />
                    <div className="flex items-center justify-between">
                      <span className="text-gray-600">注册时间</span>
                      <span className="font-medium">{userInfo.createdAt ? new Date(userInfo.createdAt).toLocaleDateString() : 'N/A'}</span>
                    </div>
                    <Separator />
                    <div className="flex items-center justify-between">
                      <span className="text-gray-600">账户状态</span>
                      <Badge variant={userInfo.status === 1 ? "default" : "destructive"}>
                        {userInfo.status === 1 ? '正常' : '禁用'}
                      </Badge>
                    </div>
                  </div>
                  
                  <div className="mt-6 space-y-3">
                    <Button 
                      variant="outline" 
                      className="w-full" 
                      onClick={() => router.push("/favorites")}
                    >
                      <Heart className="w-4 h-4 mr-2" />
                      我的收藏
                    </Button>
                    <Button 
                      variant="outline" 
                      className="w-full" 
                      onClick={() => router.push("/history")}
                    >
                      <History className="w-4 h-4 mr-2" />
                      浏览历史
                    </Button>
                    <Button 
                      variant="outline" 
                      className="w-full" 
                      onClick={() => router.push("/settings")}
                    >
                      <Settings className="w-4 h-4 mr-2" />
                      设置
                    </Button>
                    <Button 
                      variant="destructive" 
                      className="w-full" 
                      onClick={async () => {
                        await logout();
                        router.push("/");
                      }}
                    >
                      退出登录
                    </Button>
                  </div>
                </CardContent>
              </Card>
            </div>
            
            {/* 右侧编辑区域 */}
            <div className="md:w-2/3">
              <Card>
                <CardHeader>
                  <CardTitle>个人信息</CardTitle>
                </CardHeader>
                <CardContent className="space-y-6">
                  {/* 昵称编辑 */}
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-3">
                      <User className="w-5 h-5 text-gray-500" />
                      <Label>昵称</Label>
                    </div>
                    <div className="flex items-center gap-2">
                      {editingField === 'nickname' ? (
                        <>
                          <Input
                            value={tempValues.nickname || ''}
                            onChange={(e) => handleInputChange('nickname', e.target.value)}
                            className="w-48"
                          />
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={cancelEditing}
                          >
                            <X className="w-4 h-4" />
                          </Button>
                          <Button 
                            size="sm" 
                            onClick={saveChanges}
                            disabled={loading}
                          >
                            <Save className="w-4 h-4" />
                          </Button>
                        </>
                      ) : (
                        <>
                          <span className="mr-2">{userInfo.nickname || userInfo.username}</span>
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={() => startEditing('nickname')}
                          >
                            <Edit className="w-4 h-4" />
                          </Button>
                        </>
                      )}
                    </div>
                  </div>
                  
                  <Separator />
                  
                  {/* 手机号 */}
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-3">
                      <Phone className="w-5 h-5 text-gray-500" />
                      <Label>手机号</Label>
                    </div>
                    <div className="flex items-center gap-2">
                      {editingField === 'phone' ? (
                        <>
                          <Input
                            value={tempValues.phone || ''}
                            onChange={(e) => handleInputChange('phone', e.target.value)}
                            className="w-48"
                            placeholder="请输入手机号"
                          />
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={cancelEditing}
                          >
                            <X className="w-4 h-4" />
                          </Button>
                          <Button 
                            size="sm" 
                            onClick={saveChanges}
                            disabled={loading}
                          >
                            <Save className="w-4 h-4" />
                          </Button>
                        </>
                      ) : (
                        <>
                          <span className="mr-2">{userInfo.phone || '未设置'}</span>
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={() => startEditing('phone')}
                          >
                            <Edit className="w-4 h-4" />
                          </Button>
                        </>
                      )}
                    </div>
                  </div>
                  
                  <Separator />
                  
                  {/* 邮箱 */}
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-3">
                      <Mail className="w-5 h-5 text-gray-500" />
                      <Label>邮箱</Label>
                    </div>
                    <div className="flex items-center gap-2">
                      {editingField === 'email' ? (
                        <>
                          <Input
                            value={tempValues.email || ''}
                            onChange={(e) => handleInputChange('email', e.target.value)}
                            className="w-48"
                            placeholder="请输入邮箱"
                            type="email"
                          />
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={cancelEditing}
                          >
                            <X className="w-4 h-4" />
                          </Button>
                          <Button 
                            size="sm" 
                            onClick={saveChanges}
                            disabled={loading}
                          >
                            <Save className="w-4 h-4" />
                          </Button>
                        </>
                      ) : (
                        <>
                          <span className="mr-2">{userInfo.email || '未设置'}</span>
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={() => startEditing('email')}
                          >
                            <Edit className="w-4 h-4" />
                          </Button>
                        </>
                      )}
                    </div>
                  </div>
                  
                  <Separator />
                  
                  {/* 性别编辑 */}
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-3">
                      <User className="w-5 h-5 text-gray-500" />
                      <Label>性别</Label>
                    </div>
                    <div className="flex items-center gap-2">
                      {editingField === 'gender' ? (
                        <>
                          <Select 
                            value={(tempValues.gender ?? userInfo?.gender ?? 0).toString()} 
                            onValueChange={(value) => handleInputChange('gender', parseInt(value))}
                          >
                            <SelectTrigger className="w-32">
                              <SelectValue />
                            </SelectTrigger>
                            <SelectContent>
                              <SelectItem value="0">未知</SelectItem>
                              <SelectItem value="1">男</SelectItem>
                              <SelectItem value="2">女</SelectItem>
                            </SelectContent>
                          </Select>
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={cancelEditing}
                          >
                            <X className="w-4 h-4" />
                          </Button>
                          <Button 
                            size="sm" 
                            onClick={saveChanges}
                            disabled={loading}
                          >
                            <Save className="w-4 h-4" />
                          </Button>
                        </>
                      ) : (
                        <>
                          <span className="mr-2">
                            {userInfo.gender === 1 ? '男' : userInfo.gender === 2 ? '女' : '未知'}
                          </span>
                          <Button 
                            size="sm" 
                            variant="outline" 
                            onClick={() => startEditing('gender')}
                          >
                            <Edit className="w-4 h-4" />
                          </Button>
                        </>
                      )}
                    </div>
                  </div>
                  
                  <Separator />
                  
                  {/* 修改密码 */}
                  <div className="pt-4">
                    <div className="flex items-center gap-3 mb-4">
                      <Lock className="w-5 h-5 text-gray-500" />
                      <Label>修改密码</Label>
                    </div>
                    
                    <form onSubmit={handlePasswordChange} className="space-y-4">
                      <div>
                        <Label htmlFor="oldPassword" className="text-sm">当前密码</Label>
                        <Input
                          id="oldPassword"
                          type="password"
                          value={passwordForm.oldPassword}
                          onChange={(e) => handlePasswordFormChange('oldPassword', e.target.value)}
                          placeholder="请输入当前密码"
                        />
                      </div>
                      
                      <div>
                        <Label htmlFor="newPassword" className="text-sm">新密码</Label>
                        <Input
                          id="newPassword"
                          type="password"
                          value={passwordForm.newPassword}
                          onChange={(e) => handlePasswordFormChange('newPassword', e.target.value)}
                          placeholder="请输入新密码"
                        />
                      </div>
                      
                      <div>
                        <Label htmlFor="confirmPassword" className="text-sm">确认新密码</Label>
                        <Input
                          id="confirmPassword"
                          type="password"
                          value={passwordForm.confirmPassword}
                          onChange={(e) => handlePasswordFormChange('confirmPassword', e.target.value)}
                          placeholder="请再次输入新密码"
                        />
                      </div>
                      
                      <Button 
                        type="submit" 
                        className="w-full"
                        disabled={loading}
                      >
                        {loading ? '修改中...' : '修改密码'}
                      </Button>
                    </form>
                  </div>
                </CardContent>
              </Card>
            </div>
          </div>
        </div>
      </div>
    </MainLayout>
  );
}
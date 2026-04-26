"use client";

import React, { useState } from "react";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Badge } from "@/components/ui/badge";
import { 
  Search, 
  Sparkles, 
  Star, 
  History, 
  MessageCircle, 
  User, 
  KeyRound,
  Play,
  Info
} from "lucide-react";
import { 
  searchProducts, 
  analyzeProduct, 
  getFavoriteList, 
  addFavorite, 
  getHistoryList, 
  submitFeedback,
  getProfile,
  updateProfile,
  updatePassword,
  sendSms,
  login as apiLogin,
  refreshToken,
  logout as apiLogout
} from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";

interface TestResult {
  success: boolean;
  data?: any;
  error?: string;
}

export default function ApiTestPage() {
  const { user, login: authLogin, logout: authLogout } = useAuth();
  const [testResults, setTestResults] = useState<Record<string, TestResult>>({});
  const [loading, setLoading] = useState(false);
  const [testInputs, setTestInputs] = useState({
    keyword: "篮球鞋",
    phone: "13800138000",
    smsCode: "123456",
    productId: "1",
    feedbackType: "1",
    feedbackContent: "这是一条测试反馈",
    newPassword: "new_password_123",
    oldPassword: "old_password_123",
    confirmNewPassword: "new_password_123",
    username: "test_user",
    avatarUrl: "",
    gender: "1"
  });

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const { name, value } = e.target;
    setTestInputs(prev => ({ ...prev, [name]: value }));
  };

  const runTest = async (apiCall: () => Promise<any>, testName: string) => {
    setLoading(true);
    try {
      const result = await apiCall();
      const isSuccess = result.code === 200;
      setTestResults(prev => ({
        ...prev,
        [testName]: { 
          success: isSuccess, 
          data: isSuccess ? result : undefined,
          error: isSuccess ? undefined : (result.message || '请求失败')
        }
      }));
      if (isSuccess) {
        toast.success(`${testName}测试成功`);
      } else {
        toast.error(`${testName}测试失败: ${result.message}`);
      }
    } catch (error: any) {
      console.error(`${testName}测试失败:`, error);
      const errorMessage = error.message || '请求失败';
      setTestResults(prev => ({
        ...prev,
        [testName]: { 
          success: false, 
          error: errorMessage,
          data: undefined
        }
      }));
      toast.error(`${testName}测试失败: ${errorMessage}`);
    } finally {
      setLoading(false);
    }
  };

  const tests = {
    // 用户中心模块
    login: () => runTest(
      () => apiLogin({ 
        loginType: 1, 
        account: testInputs.username, 
        password: testInputs.oldPassword 
      }), 
      "用户登录"
    ),
    getProfile: () => runTest(getProfile, "获取用户信息"),
    updateProfile: () => runTest(
      () => updateProfile({ 
        nickname: testInputs.username,
        avatarUrl: testInputs.avatarUrl,
        gender: parseInt(testInputs.gender)
      }), 
      "更新用户信息"
    ),
    updatePassword: () => runTest(
      () => updatePassword({ 
        oldPassword: testInputs.oldPassword, 
        newPassword: testInputs.newPassword, 
        confirmPassword: testInputs.confirmNewPassword 
      }), 
      "修改密码"
    ),
    sendSms: () => runTest(
      () => sendSms({ phone: testInputs.phone, type: 2 }), // 添加type参数
      "发送短信验证码"
    ),
    refreshToken: () => runTest(
      () => refreshToken({ refreshToken: "test_refresh_token" }), 
      "刷新Token"
    ),
    logout: () => runTest(apiLogout, "用户登出"),

    // 商品分析模块
    searchProducts: () => runTest(
      () => searchProducts({ 
        userId: user?.userId.toString() || "1", 
        keyword: testInputs.keyword 
      }), 
      "商品搜索"
    ),
    analyzeProduct: () => runTest(
      () => analyzeProduct({ 
        userId: user?.userId.toString() || "1",
        list: [{
          name: testInputs.keyword,
          platforms: [{
            platform: "测试平台",
            shopName: "测试店铺",
            price: 99.99
          }]
        }]
      }), 
      "AI分析"
    ),

    // 用户行为模块
    getFavoriteList: () => runTest(getFavoriteList, "获取收藏列表"),
    addFavorite: () => runTest(
      () => addFavorite({ 
        productId: parseInt(testInputs.productId), 
        productName: testInputs.keyword, 
        productImage: "", 
        productPrice: 99.99,
        productPlatforms: [{
          platform: "测试平台",
          shopName: "测试店铺",
          price: 99.99
        }],
        userId: user?.userId.toString() || "1" 
      }), 
      "添加收藏"
    ),
    getHistoryList: () => runTest(getHistoryList, "获取浏览历史"),
    submitFeedback: () => runTest(
      () => submitFeedback({ 
        productId: parseInt(testInputs.productId), 
        feedbackType: parseInt(testInputs.feedbackType), 
        content: testInputs.feedbackContent 
      }), 
      "提交反馈"
    )
  };

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="max-w-6xl mx-auto">
          <Card>
            <CardHeader className="text-center">
              <CardTitle className="text-2xl font-bold flex items-center justify-center gap-2">
                <Info className="w-6 h-6" />
                API接口测试
              </CardTitle>
              <CardDescription>
                测试所有API接口的功能和连通性
              </CardDescription>
            </CardHeader>
            <CardContent>
              <Tabs defaultValue="user" className="w-full">
                <TabsList className="grid w-full grid-cols-4">
                  <TabsTrigger value="user">用户中心</TabsTrigger>
                  <TabsTrigger value="product">商品分析</TabsTrigger>
                  <TabsTrigger value="behavior">用户行为</TabsTrigger>
                  <TabsTrigger value="other">其他</TabsTrigger>
                </TabsList>
                
                <TabsContent value="user" className="space-y-4 mt-4">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div className="space-y-2">
                      <Label>用户名</Label>
                      <Input 
                        name="username" 
                        value={testInputs.username} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>旧密码</Label>
                      <Input 
                        name="oldPassword" 
                        type="password" 
                        value={testInputs.oldPassword} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>新密码</Label>
                      <Input 
                        name="newPassword" 
                        type="password" 
                        value={testInputs.newPassword} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>确认新密码</Label>
                      <Input 
                        name="confirmNewPassword" 
                        type="password" 
                        value={testInputs.confirmNewPassword} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>手机号</Label>
                      <Input 
                        name="phone" 
                        value={testInputs.phone} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>性别 (0=未知, 1=男, 2=女)</Label>
                      <Input 
                        name="gender" 
                        value={testInputs.gender} 
                        onChange={handleInputChange} 
                      />
                    </div>
                  </div>
                  
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 mt-4">
                    <Button onClick={tests.login} disabled={loading}>
                      <User className="w-4 h-4 mr-2" />
                      用户登录
                    </Button>
                    <Button onClick={tests.getProfile} disabled={loading}>
                      <User className="w-4 h-4 mr-2" />
                      获取用户信息
                    </Button>
                    <Button onClick={tests.updateProfile} disabled={loading}>
                      <User className="w-4 h-4 mr-2" />
                      更新用户信息
                    </Button>
                    <Button onClick={tests.updatePassword} disabled={loading}>
                      <KeyRound className="w-4 h-4 mr-2" />
                      修改密码
                    </Button>
                    <Button onClick={tests.sendSms} disabled={loading}>
                      <MessageCircle className="w-4 h-4 mr-2" />
                      发送验证码
                    </Button>
                    <Button onClick={tests.logout} disabled={loading}>
                      <User className="w-4 h-4 mr-2" />
                      用户登出
                    </Button>
                  </div>
                </TabsContent>
                
                <TabsContent value="product" className="space-y-4 mt-4">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div className="space-y-2">
                      <Label>关键词</Label>
                      <Input 
                        name="keyword" 
                        value={testInputs.keyword} 
                        onChange={handleInputChange} 
                      />
                    </div>
                  </div>
                  
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-4">
                    <Button onClick={tests.searchProducts} disabled={loading}>
                      <Search className="w-4 h-4 mr-2" />
                      商品搜索
                    </Button>
                    <Button onClick={tests.analyzeProduct} disabled={loading}>
                      <Sparkles className="w-4 h-4 mr-2" />
                      AI分析
                    </Button>
                  </div>
                </TabsContent>
                
                <TabsContent value="behavior" className="space-y-4 mt-4">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div className="space-y-2">
                      <Label>商品ID</Label>
                      <Input 
                        name="productId" 
                        type="number" 
                        value={testInputs.productId} 
                        onChange={handleInputChange} 
                      />
                    </div>
                    <div className="space-y-2">
                      <Label>反馈类型</Label>
                      <Input 
                        name="feedbackType" 
                        value={testInputs.feedbackType} 
                        onChange={handleInputChange} 
                      />
                    </div>
                  </div>
                  
                  <div className="space-y-2">
                    <Label>反馈内容</Label>
                    <Textarea 
                      name="feedbackContent" 
                      value={testInputs.feedbackContent} 
                      onChange={(e) => setTestInputs({...testInputs, feedbackContent: e.target.value})} 
                      rows={3}
                    />
                  </div>
                  
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 mt-4">
                    <Button onClick={tests.getFavoriteList} disabled={loading}>
                      <Star className="w-4 h-4 mr-2" />
                      获取收藏列表
                    </Button>
                    <Button onClick={tests.addFavorite} disabled={loading}>
                      <Star className="w-4 h-4 mr-2" />
                      添加收藏
                    </Button>
                    <Button onClick={tests.getHistoryList} disabled={loading}>
                      <History className="w-4 h-4 mr-2" />
                      获取浏览历史
                    </Button>
                    <Button onClick={tests.submitFeedback} disabled={loading}>
                      <MessageCircle className="w-4 h-4 mr-2" />
                      提交反馈
                    </Button>
                  </div>
                </TabsContent>
                
                <TabsContent value="other" className="space-y-4 mt-4">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <Button onClick={tests.refreshToken} disabled={loading}>
                      <KeyRound className="w-4 h-4 mr-2" />
                      刷新Token
                    </Button>
                  </div>
                </TabsContent>
              </Tabs>
              
              {/* 测试结果显示 */}
              <div className="mt-8">
                <h3 className="text-lg font-medium mb-4">测试结果</h3>
                <div className="space-y-3">
                  {Object.entries(testResults).map(([testName, result]) => (
                    <Card key={testName} className="p-3">
                      <div className="flex justify-between items-center">
                        <div className="font-medium">{testName}</div>
                        <Badge variant={result.success ? "default" : "destructive"}>
                          {result.success ? "成功" : "失败"}
                        </Badge>
                      </div>
                      <div className="mt-2 text-sm text-gray-600 break-all max-h-24 overflow-y-auto">
                        {result.success 
                          ? (result.data ? JSON.stringify(result.data, null, 2) : '无数据') 
                          : (result.error || '未知错误')}
                      </div>
                    </Card>
                  ))}
                </div>
              </div>
            </CardContent>
          </Card>
        </div>
      </div>
    </MainLayout>
  );
}
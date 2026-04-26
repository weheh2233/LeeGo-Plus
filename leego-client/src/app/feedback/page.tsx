"use client";

import React, { useState, useEffect } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { AlertTriangle, MessageCircle, CheckCircle, Send } from "lucide-react";
import { submitFeedback } from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import { Suspense } from 'react';

// 内部组件，使用 useSearchParams
function FeedbackPageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { user } = useAuth();
  const [formData, setFormData] = useState({
    productId: 0,
    feedbackType: 1,
    content: ""
  });
  const [loading, setLoading] = useState(false);

  // 从URL参数中获取商品ID（如果有的话）
  useEffect(() => {
    const productIdFromUrl = searchParams.get('productId');
    if (productIdFromUrl) {
      setFormData(prev => ({
        ...prev,
        productId: Number(productIdFromUrl)
      }));
    }
  }, [searchParams]);

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement> | { name: string; value: string | number }) => {
    let name, value;
    
    if ('target' in e) {
      // 是事件对象
      name = e.target.name;
      value = e.target.value;
    } else {
      // 是自定义对象
      name = e.name;
      value = e.value;
    }
    
    setFormData(prev => ({
      ...prev,
      [name]: value
    }));
  };

  const handleFeedbackSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }
    
    if (!formData.content.trim()) {
      toast.error("请输入反馈内容");
      return;
    }
    
    if (formData.content.trim().length < 10) {
      toast.error("反馈内容至少需要10个字符");
      return;
    }

    setLoading(true);
    try {
      const response = await submitFeedback({
        productId: formData.productId > 0 ? formData.productId : undefined,
        feedbackType: Number(formData.feedbackType),
        content: formData.content
      });
      
      if (response.code === 200) {
        toast.success("反馈提交成功，感谢您的建议！");
        setFormData({
          productId: 0,
          feedbackType: 1,
          content: ""
        });
        // 如果有productId参数，清除它
        if (searchParams.get('productId')) {
          router.push('/feedback');
        }
      } else {
        toast.error(response.message || "反馈提交失败");
      }
    } catch (error) {
      console.error("反馈提交失败:", error);
      toast.error("反馈提交失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="max-w-2xl mx-auto">
          <Card>
            <CardHeader className="text-center">
              <CardTitle className="text-2xl font-bold flex items-center justify-center gap-2">
                <MessageCircle className="w-6 h-6" />
                用户反馈
              </CardTitle>
              <CardDescription>帮助我们改进产品，提升服务质量</CardDescription>
            </CardHeader>
            <form onSubmit={handleFeedbackSubmit}>
              <CardContent className="space-y-6">
                {/* 如果有商品ID，显示只读的商品ID信息 */}
                {formData.productId > 0 && (
                  <div className="space-y-2">
                    <Label>关联商品ID</Label>
                    <div className="px-4 py-2 bg-slate-50 rounded-md text-slate-700 font-medium">
                      {formData.productId}
                    </div>
                    <p className="text-sm text-gray-500">
                      此反馈将关联到该商品，帮助我们改进AI分析结果
                    </p>
                  </div>
                )}
                
                <div className="space-y-2">
                  <Label htmlFor="feedbackType">反馈类型 *</Label>
                  <Select 
                    value={formData.feedbackType.toString()} 
                    onValueChange={(value) => handleInputChange({ name: 'feedbackType', value: Number(value) })}
                  >
                    <SelectTrigger className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="1">误判智商税</SelectItem>
                      <SelectItem value="2">漏报智商税</SelectItem>
                      <SelectItem value="3">价格错误</SelectItem>
                      <SelectItem value="4">推荐不相关</SelectItem>
                    </SelectContent>
                  </Select>
                  <p className="text-sm text-gray-500">
                    请选择您反馈的类型，帮助我们更好地改进AI分析结果
                  </p>
                </div>
                
                <div className="space-y-2">
                  <Label htmlFor="content">反馈内容 *</Label>
                  <Textarea
                    id="content"
                    name="content"
                    placeholder="请详细描述您的反馈内容，包括具体问题和改进建议..."
                    value={formData.content}
                    onChange={handleInputChange}
                    rows={6}
                  />
                  <p className="text-sm text-gray-500">
                    最少10个字符，我们会认真对待每一条反馈
                  </p>
                </div>
              </CardContent>
              <CardFooter>
                <Button 
                  className="w-full" 
                  type="submit" 
                  disabled={loading}
                >
                  {loading ? (
                    <div className="flex items-center justify-center">
                      <Send className="w-4 h-4 mr-2 animate-spin" />
                      提交中...
                    </div>
                  ) : (
                    <div className="flex items-center justify-center">
                      <Send className="w-4 h-4 mr-2" />
                      提交反馈
                    </div>
                  )}
                </Button>
              </CardFooter>
            </form>
          </Card>
          
          <div className="mt-8 grid grid-cols-1 md:grid-cols-3 gap-4">
            <div className="bg-blue-50 p-4 rounded-lg border border-blue-100">
              <div className="flex items-center gap-2 mb-2">
                <AlertTriangle className="w-5 h-5 text-blue-600" />
                <h3 className="font-medium text-blue-800">反馈处理流程</h3>
              </div>
              <p className="text-sm text-blue-700">
                您的反馈将经过审核和处理，我们会在3-5个工作日内给予回复
              </p>
            </div>
            
            <div className="bg-green-50 p-4 rounded-lg border border-green-100">
              <div className="flex items-center gap-2 mb-2">
                <CheckCircle className="w-5 h-5 text-green-600" />
                <h3 className="font-medium text-green-800">持续改进</h3>
              </div>
              <p className="text-sm text-green-700">
                我们会根据用户反馈不断优化AI算法，提高分析准确性
              </p>
            </div>
            
            <div className="bg-purple-50 p-4 rounded-lg border border-purple-100">
              <div className="flex items-center gap-2 mb-2">
                <MessageCircle className="w-5 h-5 text-purple-600" />
                <h3 className="font-medium text-purple-800">互动交流</h3>
              </div>
              <p className="text-sm text-purple-700">
                欢迎随时提出宝贵意见，让我们一起打造更好的产品
              </p>
            </div>
          </div>
        </div>
      </div>
    </MainLayout>
  );
}

// 主页面组件，用 Suspense 包裹
export default function FeedbackPage() {
  return (
    <Suspense fallback={
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="max-w-2xl mx-auto">
            <div className="text-center">
              <h1 className="text-2xl font-bold mb-2">用户反馈</h1>
              <p className="text-gray-600">正在加载...</p>
            </div>
          </div>
        </div>
      </MainLayout>
    }>
      <FeedbackPageContent />
    </Suspense>
  );
}
'use client';

import React, { useState, useEffect } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { 
  TrendingUp, 
  AlertTriangle, 
  Shield, 
  Users,
  CheckCircle2,
  XCircle,
  Clock,
  Sparkles,
  MessageCircle
} from "lucide-react";
import { analyzeProduct } from "@/lib/api";
import { Product, PlatformPrice } from '@/types/api';
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import CircularProgress from "@/components/ui/CircularProgress";
import { Suspense } from 'react';

interface AnalysisResult {
  productName: string;
  ligou_value: number; // 理购值
  ligou_level: string; // 理购等级
  analysis: string; // 分析内容
  legal_warning?: {
    laws: {
      name: string;
      article: string;
    }[];
  } | null;
  cultural_heritage?: string | null; // 文化底蕴
  zero_cost_alternative?: string | null; // 0成本替代方案
}

// 内部组件，使用 useSearchParams
function AnalyzePageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const productData = searchParams.get("productData");
  const [products, setProducts] = useState<Product[]>([]);
  const [results, setResults] = useState<AnalysisResult[]>([]);
  const [loading, setLoading] = useState(true);
  const { user } = useAuth();

  useEffect(() => {
    if (productData) {
      try {
        let decodedData = productData; // 默认使用原始数据
        try {
          // 尝试解码，如果失败则使用原始数据
          decodedData = decodeURIComponent(productData);
        } catch (uriError) {
          // 如果是URI错误，则使用原始数据
          if (uriError instanceof URIError) {
            console.warn("URL参数已是解码状态，使用原始数据:", uriError);
            decodedData = productData;
          } else {
            throw uriError; // 重新抛出非URIError的错误
          }
        }
        
        const parsedData = JSON.parse(decodedData);
        setProducts(Array.isArray(parsedData) ? parsedData : [parsedData]);
      } catch (error) {
        console.error("解析商品数据失败:", error);
        toast.error("商品数据格式错误");
      }
    }
  }, [productData]);

  const performAnalysis = async () => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    if (products.length === 0) {
      toast.error("没有商品数据可分析");
      return;
    }

    setLoading(true);
    try {
      // 从URL参数中提取budget和gender
      const budgetParam = searchParams.get("budget");
      const genderParam = searchParams.get("gender");
      
      const requestBody: any = {
        userId: user.userId.toString(),
        list: products,
      };
      
      // 只有当参数存在时才添加到请求体中
      if (budgetParam) {
        requestBody.budget = parseFloat(budgetParam);
      }
      if (genderParam) {
        requestBody.gender = genderParam;
      }

      const response = await analyzeProduct(requestBody);

      console.log("AI分析响应:", response); // 添加日志查看后端返回数据

      // 检查是否是取消的请求
      if (response.code === -1 && response.message === '请求已取消') {
        console.log("分析请求已被取消");
        return; // 直接返回，不设置结果也不显示错误
      }

      if (response.code === 200 || response.code === 0) {
        console.log("分析结果数据:", response.data); // 添加日志查看具体数据
        // 根据实际API响应结构，data字段直接是数组
        setResults(response.data || []);
      } else {
        toast.error(response.message || "分析失败");
      }
    } catch (error) {
      // 检查是否是AbortError（请求被取消）
      if (error instanceof Error && error.name === 'AbortError') {
        console.log("分析请求被取消");
        return; // 静默处理，不显示错误
      }
      
      console.error("分析失败:", error);
      toast.error("分析失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (user && products.length > 0) {
      performAnalysis();
    }
  }, [user, products]);

  const getRecommendationColor = (level: string) => {
    if (level.includes("强烈推荐") || level.includes("推荐购买")) return "text-emerald-600 bg-emerald-50";
    if (level.includes("一般")) return "text-yellow-600 bg-yellow-50";
    if (level.includes("不推荐")) return "text-red-600 bg-red-50";
    return "text-gray-600 bg-gray-50";
  };

  const getRecommendationIcon = (level: string) => {
    if (level.includes("强烈推荐") || level.includes("推荐购买")) return <CheckCircle2 className="w-5 h-5 text-emerald-600" />;
    if (level.includes("一般")) return <Clock className="w-5 h-5 text-yellow-600" />;
    if (level.includes("不推荐")) return <XCircle className="w-5 h-5 text-red-600" />;
    return <Sparkles className="w-5 h-5 text-blue-600" />;
  };

  const getMinPrice = (platforms: PlatformPrice[]) => {
    return Math.min(...platforms.map(p => p.price));
  };

  if (loading && results.length === 0) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">AI深度分析</h1>
            <p className="text-gray-600">正在分析商品，请稍候...</p>
          </div>
          
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {[...Array(2)].map((_, idx) => (
              <Card key={idx} className="overflow-hidden">
                <CardHeader>
                  <CardTitle><Skeleton className="h-6 w-3/4" /></CardTitle>
                </CardHeader>
                <CardContent>
                  <div className="flex flex-col md:flex-row items-center gap-6 p-4">
                    <Skeleton className="h-24 w-24 rounded-full" />
                    <div className="flex-1 space-y-3">
                      <Skeleton className="h-6 w-full" />
                      <Skeleton className="h-4 w-5/6" />
                      <div className="flex gap-2 mt-2">
                        <Skeleton className="h-8 w-24" />
                        <Skeleton className="h-8 w-24" />
                      </div>
                    </div>
                  </div>
                  
                  <div className="mt-4 space-y-3">
                    <Skeleton className="h-4 w-full" />
                    <Skeleton className="h-4 w-5/6" />
                    <Skeleton className="h-4 w-4/6" />
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        </div>
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="flex flex-col md:flex-row gap-8 items-center justify-between">
          {/* 左侧内容 */}
          <div className="md:w-1/2">
            <Card>
              <CardHeader>
                <CardTitle>{products.length > 0 ? products[0]?.name || "未知商品" : "未知商品"}</CardTitle>
                <CardContent className="flex items-center">
                  {products.length > 0 && products[0]?.platforms && products[0].platforms.length > 0 ? (
                    <span className="text-red-500 text-2xl font-bold mr-2">
                      ¥{getMinPrice(products[0].platforms).toFixed(2)}
                    </span>
                  ) : (
                    <span className="text-red-500 text-2xl font-bold mr-2">¥0.00</span>
                  )}
                  {results.length > 0 && results[0]?.ligou_level && (
                    <Badge variant="secondary" className="text-lg ml-2">
                      {results[0].ligou_level}
                    </Badge>
                  )}
                </CardContent>
              </CardHeader>
              {/* AI分析结果等其他内容 */}
              <CardContent>
                {results && results.length > 0 && results.map((result, index) => (
                  <div key={index}>
                    <div className="mb-5">
                      <h3 className="font-medium text-gray-900 mb-2 flex items-center gap-2">
                        <TrendingUp className="w-5 h-5 text-[#1677ff]" />
                        AI分析结果
                      </h3>
                      <p className="text-gray-700 leading-relaxed">{result.analysis}</p>
                    </div>
                    
                    {/* 文化底蕴 */}
                    {result.cultural_heritage && (
                      <div className="mb-5 p-4 bg-blue-50 rounded-lg border border-blue-100">
                        <h3 className="font-medium text-blue-800 mb-2 flex items-center gap-2">
                          <Shield className="w-5 h-5" />
                          文化底蕴
                        </h3>
                        <p className="text-blue-800">{result.cultural_heritage}</p>
                      </div>
                    )}
                    
                    {/* 法律警示 */}
                    {result.legal_warning && result.legal_warning.laws && result.legal_warning.laws.length > 0 && (
                      <div className="mb-5 p-4 bg-amber-50 rounded-lg border border-amber-100">
                        <h3 className="font-medium text-amber-800 mb-2 flex items-center gap-2">
                          <AlertTriangle className="w-5 h-5" />
                          法律警示
                        </h3>
                        <ul className="space-y-2">
                          {result.legal_warning.laws.map((law, idx) => (
                            <li key={idx} className="text-amber-700">
                              <strong>{law.name}:</strong> {law.article}
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}
                    
                    {/* 0成本替代方案 */}
                    {result.zero_cost_alternative && (
                      <div className="mb-5 p-4 bg-emerald-50 rounded-lg border border-emerald-100">
                        <h3 className="font-medium text-emerald-800 mb-2 flex items-center gap-2">
                          <Users className="w-5 h-5" />
                          0成本替代方案
                        </h3>
                        <p className="text-emerald-800">{result.zero_cost_alternative}</p>
                      </div>
                    )}
                  </div>
                ))}
                {!results || results.length === 0 ? (
                  <div className="text-center py-8 text-gray-500">
                    暂无分析结果
                  </div>
                ) : null}
                
                {/* 反馈按钮 */}
                <div className="mt-6 pt-4 border-t border-gray-200">
                  <Button 
                    variant="outline" 
                    className="w-full"
                    onClick={() => router.push('/feedback')}
                  >
                    <MessageCircle className="w-4 h-4 mr-2" />
                    反馈问题
                  </Button>
                  <p className="text-xs text-gray-500 mt-2 text-center">
                    如果您发现分析结果有误，欢迎提交反馈帮助我们改进
                  </p>
                </div>
              </CardContent>
            </Card>
          </div>

          {/* 右侧内容 - 理购值的环形图和数值 */}
          <div className="md:w-1/2 flex flex-col items-center justify-center">
            <CircularProgress 
              value={results.length > 0 ? results[0].ligou_value : 0} 
              size={500} 
              strokeWidth={24} 
              label="理购值" 
              className=""
              labelClassName="text-5xl font-bold mt-2"
              valueClassName="text-8xl font-bold"
              animateFill={true}
            />
          </div>
        </div>
      </div>
    </MainLayout>
  );
}

// 主页面组件，用 Suspense 包裹
export default function AnalyzePage() {
  return (
    <Suspense fallback={
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">AI深度分析</h1>
            <p className="text-gray-600">正在加载...</p>
          </div>
        </div>
      </MainLayout>
    }>
      <AnalyzePageContent />
    </Suspense>
  );
}

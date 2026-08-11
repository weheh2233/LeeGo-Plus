'use client';

import React, { useState, useEffect, useCallback, useRef } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Search, ShoppingCart, Star, TrendingDown, TrendingUp, ExternalLink } from "lucide-react";
import { searchProducts, addFavorite } from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import { Product, PlatformPrice } from '@/types/api';
import { Suspense } from 'react';

// 内部组件，使用 useSearchParams
function SearchPageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const keyword = searchParams.get("keyword") || "";
  const budgetParam = searchParams.get("budget") || "";
  const [products, setProducts] = useState<Product[]>([]);
  const [queryId, setQueryId] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const { user } = useAuth();
  const abortControllerRef = useRef<AbortController | null>(null);

  const performSearch = useCallback(async () => {
    if (!keyword) return;

    // 如果有正在进行的请求，取消它
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }

    // 创建新的AbortController
    const controller = new AbortController();
    abortControllerRef.current = controller;

    setLoading(true);
    try {
      // 构建请求数据，符合API文档中的ProductSearchRequest格式
      const requestData = {
        userId: user?.userId?.toString() || '',
        keyword,
        ...(budgetParam && { budget: parseFloat(budgetParam) }),  // 只有在budgetParam存在时才添加
        gender: user?.gender === 1 ? "女" : "男", // 根据用户信息动态设置性别
      };

      const response = await searchProducts(requestData, controller.signal);

      // 检查请求是否被取消
      if (!controller.signal.aborted) {
        if (response.code === 200) {
          setQueryId(response.data.queryId || "");
          setProducts(response.data.list || []);
        } else {
          toast.error(response.message || "搜索失败");
        }
      }
    } catch (error) {
      // 忽略被取消的请求错误
      if (error instanceof Error) {
        if (error.name === 'AbortError') {
          // 请求被取消是正常行为，不需要显示错误消息
          console.log("请求被取消");
          return; // 直接返回，不显示错误
        }
        console.error("搜索失败:", error);
        toast.error("搜索失败，请稍后重试");
      }
    } finally {
      if (!controller.signal.aborted) {
        setLoading(false);
      }
      // 请求完成后清理引用
      if (abortControllerRef.current === controller) {
        abortControllerRef.current = null;
      }
    }
  }, [keyword, budgetParam, user]);

  useEffect(() => {
    if (keyword) {
      performSearch();
    } else {
      setLoading(false);
    }

    // 清理函数，在组件卸载或依赖项变化时取消任何待处理的请求
    return () => {
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, [performSearch, keyword, budgetParam]);

  const handleAnalyze = (product: Product) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }
    if (!queryId) {
      toast.error("缺少搜索上下文，请重新搜索");
      return;
    }
    const budget = Number(budgetParam);
    if (!Number.isFinite(budget) || budget <= 0) {
      toast.error("请先设置大于0的预算");
      return;
    }
    if (!product.productId) {
      toast.error("商品缺少有效ID，暂时无法分析");
      return;
    }

    router.push(
      `/analyze?productId=${product.productId}&queryId=${encodeURIComponent(queryId)}`
    );
  };

  const handleAddFavorite = async (product: Product) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    try {
      // 计算最低价格
      const minPrice = getMinPrice(product.platforms);
      
      // 生成基于商品名称的唯一ID（因为RAG返回的商品没有ID）
      const productId = generateProductId(product.name);
      
      console.log('📦 准备收藏商品:', {
        productId,
        productName: product.name,
        productPrice: minPrice,
        productImage: product.img || "/default-product.png",
        productPlatforms: product.platforms,
        userId: user.userId.toString()
      });
      
      const response = await addFavorite({
        productId: productId,
        productName: product.name,
        productPrice: minPrice,
        productImage: product.img || "/default-product.png",  // 使用默认商品图片
        productPlatforms: product.platforms.map(platform => ({
          platform: platform.platform,
          shopName: platform.shopName,
          price: platform.price
        })),
        userId: user.userId.toString(),
      });

      if (response.code === 200) {
        toast.success("已添加到收藏");
      } else {
        toast.error(response.message || "添加收藏失败");
      }
    } catch (error) {
      console.error("添加收藏失败:", error);
      toast.error("添加收藏失败，请稍后重试");
    }
  };

  // 生成基于商品名称的唯一ID
  const generateProductId = (productName: string): number => {
    let hash = 0;
    for (let i = 0; i < productName.length; i++) {
      const char = productName.charCodeAt(i);
      hash = ((hash << 5) - hash) + char;
      hash = hash & hash; // Convert to 32bit integer
    }
    return Math.abs(hash);
  };

  const getMinPrice = (platforms: PlatformPrice[]) => {
    return Math.min(...platforms.map(p => p.price));
  };

  const getMaxPrice = (platforms: PlatformPrice[]) => {
    return Math.max(...platforms.map(p => p.price));
  };

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="mb-8 text-center">
          <h1 className="text-3xl font-bold text-gray-900 mb-2">搜索结果</h1>
          <p className="text-gray-600">
            找到包含 "<span className="text-[#1677ff] font-medium">{keyword}</span>" 的商品
            {budgetParam && <span>，预算不超过 <span className="text-[#1677ff] font-medium">¥{budgetParam}</span></span>}
          </p>
        </div>

        {loading ? (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
            {[...Array(6)].map((_, idx) => (
              <Card key={idx} className="overflow-hidden">
                <Skeleton className="w-full h-48" />
                <CardContent className="p-4">
                  <Skeleton className="h-6 w-3/4 mb-2" />
                  <Skeleton className="h-4 w-1/2 mb-4" />
                  <Skeleton className="h-8 w-full mb-2" />
                  <div className="flex gap-2">
                    <Skeleton className="h-6 w-1/3" />
                    <Skeleton className="h-6 w-1/3" />
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
            {products.length > 0 ? (
              products.map((product, index) => (
                <Card key={index} className="overflow-hidden group hover:shadow-lg transition-shadow">
                  <div className="relative">
                    <img
                      src={product.img || "/default-product.png"}
                      alt={product.name}
                      className="w-full h-48 object-contain bg-gray-50 p-4"
                      onError={(e) => {
                        const target = e.target as HTMLImageElement;
                        target.src = "/default-product.png";
                      }}
                    />
                    {product.tag && (
                      <Badge className="absolute top-3 left-3 transform -rotate-12 bg-red-500 hover:bg-red-600">
                        {product.tag}
                      </Badge>
                    )}
                  </div>
                  <CardContent className="p-4">
                    <h3 className="font-semibold text-gray-900 mb-2 line-clamp-2">{product.name}</h3>
                    
                    <div className="flex items-center mb-3">
                      <span className="text-lg font-bold text-red-500">¥{getMinPrice(product.platforms)}</span>
                      {getMinPrice(product.platforms) !== getMaxPrice(product.platforms) && (
                        <span className="mx-1 text-gray-500">-</span>
                      )}
                      {getMinPrice(product.platforms) !== getMaxPrice(product.platforms) && (
                        <span className="text-gray-500 line-through">¥{getMaxPrice(product.platforms)}</span>
                      )}
                    </div>

                    <div className="space-y-2 mb-4">
                      {product.platforms.slice(0, 3).map((platform, idx) => (
                        <div key={idx} className="flex justify-between items-center text-sm">
                          <div>
                            <span className="text-gray-600">{platform.platform}</span>
                            <p className="text-xs text-gray-500 truncate max-w-[100px]">{platform.shopName}</p>
                          </div>
                          <span className="font-medium">¥{platform.price}</span>
                        </div>
                      ))}
                      {product.platforms.length > 3 && (
                        <div className="text-center text-sm text-gray-500">
                          等 {product.platforms.length} 个平台
                        </div>
                      )}
                    </div>

                    <div className="flex gap-2">
                      <Button 
                        className="flex-1" 
                        variant="outline" 
                        onClick={() => handleAnalyze(product)}
                      >
                        <Search className="w-4 h-4 mr-1" />
                        深度分析
                      </Button>
                      <Button 
                        variant="outline" 
                        size="icon"
                        onClick={() => handleAddFavorite(product)}
                      >
                        <Star className="w-4 h-4" />
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              ))
            ) : (
              <div className="col-span-full text-center py-12">
                <div className="mx-auto w-24 h-24 bg-gray-100 rounded-full flex items-center justify-center mb-4">
                  <Search className="w-12 h-12 text-gray-400" />
                </div>
                <h3 className="text-xl font-medium text-gray-900 mb-2">未找到相关商品</h3>
                <p className="text-gray-600 mb-6">没有找到与 "{keyword}" 相关的商品，请尝试其他关键词</p>
                <Button onClick={() => router.back()}>返回上一页</Button>
              </div>
            )}
          </div>
        )}
      </div>
    </MainLayout>
  );
}

// 主页面组件，用 Suspense 包裹
export default function SearchPage() {
  return (
    <Suspense fallback={
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">搜索结果</h1>
            <p className="text-gray-600">正在加载...</p>
          </div>
        </div>
      </MainLayout>
    }>
      <SearchPageContent />
    </Suspense>
  );
}

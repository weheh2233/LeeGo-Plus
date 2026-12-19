'use client';

import React, { useState, useEffect, useCallback } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Star, ShoppingCart, ExternalLink, Trash2, ChevronLeft, ChevronRight } from "lucide-react";
import { getFavoriteList, removeFavorite, searchProducts } from '@/lib/api';
import { FavoriteItem, PageResult } from '@/types/api';
import { useAuth } from "@/contexts/AuthContext";
import { useFavorites } from "@/contexts/FavoritesContext";
import { toast } from "sonner";
import { HoverPreview } from "@/components/ui/hover-preview";
import { RESULT_CODE } from '@/config/api';

export default function FavoritesPage() {
  const router = useRouter();
  const [favorites, setFavorites] = useState<FavoriteItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [pagination, setPagination] = useState({
    pageNum: 1,
    pageSize: 9, // 每页显示9个项目
    total: 0,
    totalPages: 0
  });
  const { user } = useAuth();
  const { unmarkFavorite } = useFavorites();

  const loadFavorites = useCallback(async (pageNum: number = 1) => {
    console.log("Loading favorites for user:", user);
    
    if (!user) {
      // 不再自动跳转，而是设置空数组并停止加载
      setFavorites([]);
      setLoading(false);
      return;
    }

    setLoading(true);
    try {
      console.log(`Calling getFavoriteList with pageNum: ${pageNum}, pageSize: ${pagination.pageSize}`);
      const response = await getFavoriteList(pageNum, pagination.pageSize);
      console.log("API Response:", response);

      if (response.code === RESULT_CODE.SUCCESS) {
        const result = response.data; // 直接使用响应数据，不假设特定类型
        console.log("Full API Response:", response); // 输出整个响应
        console.log("Response Data Type:", typeof response.data);
        console.log("Response Data Content:", JSON.stringify(response.data, null, 2)); // 安全地输出数据内容
        
        // 根据实际API响应结构处理数据
        // API返回格式: { code: 200, message: "success", data: { records: [...], total: x } }
        // 所以我们需要访问 response.data.records
        const favoritesList = response.data?.records || response.data?.list || [];
        console.log("Favorites List from API:", favoritesList);
        
        setFavorites(favoritesList);
        setPagination(prevPagination => ({
          ...prevPagination,
          pageNum: pageNum, // 更新页码
          total: response.data.total || 0,
          totalPages: Math.ceil((response.data.total || 0) / prevPagination.pageSize)
        }));
      } else {
        console.error("API Error:", response.message);
        toast.error(response.message || "获取收藏列表失败");
      }
    } catch (error) {
      console.error("获取收藏列表失败:", error);
      toast.error("获取收藏列表失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  }, [user, pagination.pageSize]);

  useEffect(() => {
    loadFavorites(pagination.pageNum);
  }, [loadFavorites, pagination.pageNum]);

  const handleRemoveFavorite = async (favoriteId: number, productId: number) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }
    
    try {
      const response = await removeFavorite(favoriteId);

      if (response.code === RESULT_CODE.SUCCESS) {
        unmarkFavorite(productId);
        toast.success("已取消收藏");
        await loadFavorites(pagination.pageNum);
      } else {
        toast.error(response.message || "取消收藏失败");
      }
    } catch (error) {
      console.error("取消收藏失败:", error);
      toast.error("取消收藏失败，请稍后重试");
    }
  };

  const handleAnalyze = async (product: FavoriteItem) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }
    
    try {
      const response = await searchProducts({
        keyword: product.productName,
        pageNum: 1,
        pageSize: 20,
      });
      const list = response.data?.list || [];
      const match = list.find((item) => item.productId === product.productId);
      if (response.code === RESULT_CODE.SUCCESS && match && response.data?.queryId) {
        router.push(`/analyze?productId=${match.productId}&queryId=${encodeURIComponent(response.data.queryId)}`);
        return;
      }
    } catch (error) {
      console.error("从收藏恢复分析失败:", error);
    }
    router.push(`/search?keyword=${encodeURIComponent(product.productName)}`);
  };

  const goToPage = (page: number) => {
    if (page >= 1 && page <= pagination.totalPages) {
      setPagination(prev => ({
        ...prev,
        pageNum: page
      }));
    }
  };

  const nextPage = () => {
    if (pagination.pageNum < pagination.totalPages) {
      goToPage(pagination.pageNum + 1);
    }
  };

  const prevPage = () => {
    if (pagination.pageNum > 1) {
      goToPage(pagination.pageNum - 1);
    }
  };

  // 如果用户未登录，显示提示信息
  if (!user) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">我的收藏</h1>
            <p className="text-gray-600">登录后查看您的收藏商品</p>
          </div>
          
          <div className="text-center py-12">
            <div className="mx-auto w-24 h-24 bg-gray-100 rounded-full flex items-center justify-center mb-4">
              <Star className="w-12 h-12 text-gray-400" />
            </div>
            <h3 className="text-xl font-medium text-gray-900 mb-2">请先登录</h3>
            <p className="text-gray-600 mb-6">您需要登录才能查看收藏的商品</p>
            <Button onClick={() => router.push("/login")}>立即登录</Button>
          </div>
        </div>
      </MainLayout>
    );
  }

  if (loading) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">我的收藏</h1>
            <p className="text-gray-600">正在加载您的收藏商品...</p>
          </div>
          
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
        </div>
      </MainLayout>
    );
  }

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="mb-8 text-center">
          <h1 className="text-3xl font-bold text-gray-900 mb-2">我的收藏</h1>
          <p className="text-gray-600">您收藏的商品都在这里</p>
        </div>

        {favorites.length > 0 ? (
          <>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
              {favorites.map((item) => (
                <Card key={item.favoriteId} className="overflow-visible group hover:shadow-lg transition-shadow">
                  <div className="relative rounded-t-xl">
                    <HoverPreview preview={<img src={item.mainImage || item.productImage || "/default-product.png"} alt={item.productName} className="max-h-[280px] w-[280px] rounded-lg object-contain bg-slate-50 p-3" />} className="block">
                      <img
                        src={item.mainImage || item.productImage || "/default-product.png"}
                        alt={item.productName}
                        className="h-48 w-full rounded-t-xl bg-gray-50 p-4 object-contain"
                        onError={(e) => {
                          const target = e.target as HTMLImageElement;
                          target.src = "/default-product.png";
                        }}
                      />
                    </HoverPreview>
                  </div>
                  <CardContent className="p-4">
                    <HoverPreview preview={item.productName} className="mb-2">
                      <h3 className="font-semibold text-gray-900 line-clamp-2">{item.productName}</h3>
                    </HoverPreview>
                    
                    {item.productPrice && (
                      <div className="flex items-center mb-2">
                        <span className="text-lg font-bold text-red-500">¥{item.productPrice}</span>
                      </div>
                    )}
                    
                    {/* 平台价格信息展示 */}
                    {item.productPlatforms && item.productPlatforms.length > 0 && (
                      <div className="space-y-2 mb-4">
                        {item.productPlatforms.slice(0, 3).map((platform, idx) => (
                          <div key={idx} className="flex justify-between items-center text-sm">
                            <div>
                              <span className="text-gray-600">{platform.platform}</span>
                              <HoverPreview preview={platform.shopName} className="max-w-[100px]">
                                <p className="text-xs text-gray-500 truncate">{platform.shopName}</p>
                              </HoverPreview>
                            </div>
                            <span className="font-medium">¥{platform.price}</span>
                          </div>
                        ))}
                        {item.productPlatforms.length > 3 && (
                          <div className="text-center text-sm text-gray-500">
                            等 {item.productPlatforms.length} 个平台
                          </div>
                        )}
                      </div>
                    )}
                    
                    <div className="flex items-center mb-3">
                      <span className="text-xs text-gray-500">
                        收藏时间: {new Date(item.favoritedAt).toLocaleDateString()}
                      </span>
                    </div>

                    <div className="flex gap-2">
                      <Button 
                        className="flex-1" 
                        variant="outline" 
                        onClick={() => handleAnalyze(item)}
                      >
                        <Star className="w-4 h-4 mr-1" />
                        重新分析
                      </Button>
                      <Button 
                        variant="outline" 
                        size="icon"
                        onClick={() => handleRemoveFavorite(item.favoriteId, item.productId)}
                        title="移除收藏"
                      >
                        <Trash2 className="w-4 h-4 text-red-500" />
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>

            {/* 分页组件 */}
            {pagination.totalPages > 1 && (
              <div className="mt-8 flex items-center justify-center gap-4">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={prevPage}
                  disabled={pagination.pageNum <= 1}
                >
                  <ChevronLeft className="w-4 h-4 mr-1" />
                  上一页
                </Button>
                
                <div className="flex items-center gap-2">
                  <span className="text-sm text-gray-600">
                    第 {pagination.pageNum} 页，共 {pagination.totalPages} 页
                  </span>
                </div>
                
                <Button
                  variant="outline"
                  size="sm"
                  onClick={nextPage}
                  disabled={pagination.pageNum >= pagination.totalPages}
                >
                  下一页
                  <ChevronRight className="w-4 h-4 ml-1" />
                </Button>
              </div>
            )}
          </>
        ) : (
          <div className="text-center py-12">
            <div className="mx-auto w-24 h-24 bg-gray-100 rounded-full flex items-center justify-center mb-4">
              <Star className="w-12 h-12 text-gray-400" />
            </div>
            <h3 className="text-xl font-medium text-gray-900 mb-2">暂无收藏</h3>
            <p className="text-gray-600 mb-6">您还没有收藏任何商品，快去发现好物吧！</p>
            <Button onClick={() => router.push("/")}>去首页逛逛</Button>
          </div>
        )}
      </div>
    </MainLayout>
  );
}

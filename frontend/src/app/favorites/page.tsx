'use client';

import React, { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Star, ShoppingCart, ExternalLink, Trash2 } from "lucide-react";
import { getFavoriteList, removeFavorite } from '@/lib/api';
import { FavoriteItem } from '@/types/api';
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";

export default function FavoritesPage() {
  const router = useRouter();
  const [favorites, setFavorites] = useState<FavoriteItem[]>([]);
  const [loading, setLoading] = useState(true);
  const { user } = useAuth();

  const loadFavorites = async () => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    setLoading(true);
    try {
      const response = await getFavoriteList();

      if (response.code === 200) {
        setFavorites(response.data.list || []);
      } else {
        toast.error(response.message || "获取收藏列表失败");
      }
    } catch (error) {
      console.error("获取收藏列表失败:", error);
      toast.error("获取收藏列表失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (user) {
      loadFavorites();
    }
  }, [user]);

  const handleRemoveFavorite = async (favoriteId: number) => {
    try {
      const response = await removeFavorite(favoriteId);

      if (response.code === 200) {
        toast.success("已取消收藏");
        loadFavorites(); // 重新加载收藏列表
      } else {
        toast.error(response.message || "取消收藏失败");
      }
    } catch (error) {
      console.error("取消收藏失败:", error);
      toast.error("取消收藏失败，请稍后重试");
    }
  };

  const handleAnalyze = (product: FavoriteItem) => {
    // 将收藏的商品数据转换为分析页面所需的格式
    const productData = {
      name: product.productName,
      img: product.productImage,
      platforms: [] // 这里可能需要填充实际的价格信息
    };
    
    router.push(`/analyze?productData=${encodeURIComponent(JSON.stringify([productData]))}`);
  };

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
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
            {favorites.map((item) => (
              <Card key={item.favoriteId} className="overflow-hidden group hover:shadow-lg transition-shadow">
                <div className="relative">
                  {item.productImage ? (
                    <img
                      src={item.productImage}
                      alt={item.productName}
                      className="w-full h-48 object-contain bg-gray-50 p-4"
                      onError={(e) => {
                        const target = e.target as HTMLImageElement;
                        target.src = "/placeholder.svg";
                      }}
                    />
                  ) : (
                    <div className="w-full h-48 flex items-center justify-center bg-gray-50">
                      <Star className="w-16 h-16 text-gray-300" />
                    </div>
                  )}
                </div>
                <CardContent className="p-4">
                  <h3 className="font-semibold text-gray-900 mb-2 line-clamp-2">{item.productName}</h3>
                  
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
                      onClick={() => handleRemoveFavorite(item.favoriteId)}
                      title="移除收藏"
                    >
                      <Trash2 className="w-4 h-4 text-red-500" />
                    </Button>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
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

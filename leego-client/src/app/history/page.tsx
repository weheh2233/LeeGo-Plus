'use client';

import React, { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { History, Search, Trash2, Clock } from "lucide-react";
import { getHistoryList, removeHistory } from "@/lib/api";
import { HistoryItem } from "@/types/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";

export default function HistoryPage() {
  const router = useRouter();
  const [histories, setHistories] = useState<HistoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const { user } = useAuth();

  const loadHistories = async () => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    setLoading(true);
    try {
      const response = await getHistoryList();

      if (response.code === 200) {
        setHistories(response.data.list || []);
      } else {
        toast.error(response.message || "获取浏览历史失败");
      }
    } catch (error) {
      console.error("获取浏览历史失败:", error);
      toast.error("获取浏览历史失败，请稍后重试");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (user) {
      loadHistories();
    }
  }, [user]);

  const handleRemoveHistory = async (historyId: number) => {
    try {
      const response = await removeHistory(historyId);

      if (response.code === 200) {
        toast.success("已删除浏览记录");
        loadHistories(); // 重新加载历史列表
      } else {
        toast.error(response.message || "删除浏览记录失败");
      }
    } catch (error) {
      console.error("删除浏览记录失败:", error);
      toast.error("删除浏览记录失败，请稍后重试");
    }
  };

  const handleSearch = (keyword: string) => {
    router.push(`/search?keyword=${encodeURIComponent(keyword)}`);
  };

  if (loading) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">浏览历史</h1>
            <p className="text-gray-600">正在加载您的浏览历史...</p>
          </div>
          
          <div className="space-y-4">
            {[...Array(6)].map((_, idx) => (
              <Card key={idx}>
                <CardContent className="p-4 flex items-center justify-between">
                  <div className="flex items-center gap-4">
                    <Skeleton className="w-10 h-10 rounded-full" />
                    <div>
                      <Skeleton className="h-5 w-40 mb-2" />
                      <Skeleton className="h-4 w-32" />
                    </div>
                  </div>
                  <div className="flex gap-2">
                    <Skeleton className="h-8 w-8 rounded" />
                    <Skeleton className="h-8 w-8 rounded" />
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
          <h1 className="text-3xl font-bold text-gray-900 mb-2">浏览历史</h1>
          <p className="text-gray-600">您最近的搜索和浏览记录</p>
        </div>

        {histories.length > 0 ? (
          <div className="space-y-4">
            {histories.map((item) => (
              <Card key={item.historyId}>
                <CardContent className="p-4 flex items-center justify-between">
                  <div className="flex items-center gap-4">
                    <div className="w-10 h-10 rounded-full bg-blue-100 flex items-center justify-center">
                      <Search className="w-5 h-5 text-blue-600" />
                    </div>
                    <div>
                      <div 
                        className="font-medium text-gray-900 cursor-pointer hover:text-[#1677ff] transition-colors"
                        onClick={() => handleSearch(item.msg)}
                      >
                        {item.msg}
                      </div>
                      <div className="text-sm text-gray-500 flex items-center gap-1">
                        <Clock className="w-4 h-4" />
                        {new Date(item.viewedAt).toLocaleString()}
                      </div>
                    </div>
                  </div>
                  <div className="flex gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => handleSearch(item.msg)}
                    >
                      <Search className="w-4 h-4 mr-1" />
                      重新搜索
                    </Button>
                    <Button
                      variant="outline"
                      size="icon"
                      onClick={() => handleRemoveHistory(item.historyId)}
                      title="删除记录"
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
              <History className="w-12 h-12 text-gray-400" />
            </div>
            <h3 className="text-xl font-medium text-gray-900 mb-2">暂无浏览历史</h3>
            <p className="text-gray-600 mb-6">您还没有浏览记录，快去搜索一些商品吧！</p>
            <Button onClick={() => router.push("/")}>去首页逛逛</Button>
          </div>
        )}
      </div>
    </MainLayout>
  );
}

'use client';

import React, { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { History, Search, Trash2, Clock, ChevronLeft, ChevronRight, AlertTriangle } from "lucide-react";
import { getHistoryList, removeHistory, clearAllHistory } from "@/lib/api";
import { HistoryItem, PageResult } from "@/types/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import { HoverPreview } from "@/components/ui/hover-preview";
import { RESULT_CODE } from '@/config/api';

export default function HistoryPage() {
  const router = useRouter();
  const [histories, setHistories] = useState<HistoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [pagination, setPagination] = useState({
    pageNum: 1,
    pageSize: 10, // 每页显示10个项目
    total: 0,
    totalPages: 0
  });
  const { user } = useAuth();

  const loadHistories = async (pageNum: number = 1) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    setLoading(true);
    try {
      const response = await getHistoryList(pageNum, pagination.pageSize);

      if (response.code === RESULT_CODE.SUCCESS) {
        const result = response.data; // 直接使用响应数据
        console.log("Raw history API data:", result); // 添加日志用于调试
        console.log("Keys in history result:", Object.keys(result)); // 查看实际的键
        
        // 根据实际API响应结构处理数据，API返回格式可能包含records字段
        const historiesList = result.records || result.list || []; // 兼容records或list字段
        console.log("Setting histories:", historiesList);
        setHistories(historiesList);
        setPagination({
          pageNum: result.pageNum || pageNum,
          pageSize: result.pageSize || pagination.pageSize,
          total: result.total || 0,
          totalPages: result.totalPages || Math.ceil((result.total || 0) / pagination.pageSize)
        });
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
      loadHistories(pagination.pageNum);
    }
  }, [user, pagination.pageNum]);

  const handleRemoveHistory = async (historyId: number | undefined) => {
    // 验证 historyId 是否有效
    if (!historyId || historyId === undefined || historyId === null) {
      toast.error("无效的浏览记录ID");
      console.error("尝试删除无效的historyId:", historyId);
      return;
    }

    try {
      const response = await removeHistory(historyId);

      if (response.code === RESULT_CODE.SUCCESS) {
        toast.success("已删除浏览记录");
        loadHistories(pagination.pageNum); // 重新加载当前页的历史列表
      } else {
        toast.error(response.message || "删除浏览记录失败");
      }
    } catch (error) {
      console.error("删除浏览记录失败:", error);
      toast.error("删除浏览记录失败，请稍后重试");
    }
  };

  const handleClearAllHistory = async () => {
    if (!confirm("确定要清空所有浏览历史吗？此操作不可恢复！")) {
      return;
    }

    try {
      const response = await clearAllHistory();

      if (response.code === RESULT_CODE.SUCCESS) {
        toast.success("已清空所有浏览历史");
        loadHistories(1); // 重新加载第一页
      } else {
        toast.error(response.message || "清空浏览历史失败");
      }
    } catch (error) {
      console.error("清空浏览历史失败:", error);
      toast.error("清空浏览历史失败，请稍后重试");
    }
  };

  const parseProductIds = (value?: string) => {
    if (!value) return [];
    try {
      const parsed = JSON.parse(value);
      if (Array.isArray(parsed)) return parsed.map(Number).filter((id) => Number.isInteger(id) && id > 0);
    } catch {
      // Older records use a comma-separated string.
    }
    return value.split(',').map((id) => Number(id.trim())).filter((id) => Number.isInteger(id) && id > 0);
  };

  const handleOpenHistory = (item: HistoryItem) => {
    const productId = parseProductIds(item.resultProductIds)[0];
    if (item.queryId && productId) {
      router.push(`/analyze?productId=${productId}&queryId=${encodeURIComponent(item.queryId)}`);
      return;
    }
    const query = new URLSearchParams({ keyword: item.msg });
    if (item.queryId) query.set('queryId', item.queryId);
    router.push(`/search?${query.toString()}`);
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
        <div className="mb-8">
          <div className="flex items-center justify-between">
            <div className="text-center flex-1">
              <h1 className="text-3xl font-bold text-gray-900 mb-2">浏览历史</h1>
              <p className="text-gray-600">您最近的搜索和浏览记录</p>
            </div>
            {histories.length > 0 && (
              <Button
                variant="destructive"
                onClick={handleClearAllHistory}
                className="flex items-center gap-2"
              >
                <AlertTriangle className="w-4 h-4" />
                清空全部
              </Button>
            )}
          </div>
        </div>

        {histories.length > 0 ? (
          <>
            <div className="space-y-4">
              {histories.map((item, index) => {
                // 使用 id 或 historyId，优先使用 id（后端返回的字段）
                const recordId = item.id || item.historyId;
                
                return (
                  <Card key={`${recordId || index}`}>
                    <CardContent className="p-4 flex items-center justify-between">
                      <div className="flex items-center gap-4">
                        <div className="w-10 h-10 rounded-full bg-blue-100 flex items-center justify-center">
                          <Search className="w-5 h-5 text-blue-600" />
                        </div>
                        <div>
                          <div 
                            className="font-medium text-gray-900 cursor-pointer hover:text-[#1677ff] transition-colors"
                            onClick={() => handleOpenHistory(item)}
                          >
                            <HoverPreview preview={item.msg}>
                              <span className="block max-w-[min(58vw,520px)] truncate">{item.msg}</span>
                            </HoverPreview>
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
                          onClick={() => handleOpenHistory(item)}
                        >
                          <Search className="w-4 h-4 mr-1" />
                          打开原分析
                        </Button>
                        <Button
                          variant="outline"
                          size="icon"
                          onClick={() => handleRemoveHistory(recordId)}
                          title="删除记录"
                        >
                          <Trash2 className="w-4 h-4 text-red-500" />
                        </Button>
                      </div>
                    </CardContent>
                  </Card>
                );
              })}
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

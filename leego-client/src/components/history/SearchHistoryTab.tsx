'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { useRouter } from 'next/navigation';
import { AlertTriangle, Clock, History, Search, Sparkles, Trash2 } from 'lucide-react';
import { Card, CardContent } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { HoverPreview } from '@/components/ui/hover-preview';
import { clearAllHistory, getHistoryList, removeHistory } from '@/lib/api';
import { HistoryItem } from '@/types/api';
import { useAuth } from '@/contexts/AuthContext';
import { RESULT_CODE } from '@/config/api';
import { toast } from 'sonner';
import { HistoryPagination } from './HistoryPagination';

const PAGE_SIZE = 10;

export function SearchHistoryTab() {
  const router = useRouter();
  const { user, isLoading: authLoading } = useAuth();
  const [histories, setHistories] = useState<HistoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [pageNum, setPageNum] = useState(1);
  const [total, setTotal] = useState(0);
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const loadHistories = useCallback(async (page: number) => {
    if (!user) {
      toast.error('请先登录');
      router.push('/login');
      return;
    }
    setLoading(true);
    try {
      const response = await getHistoryList(page, PAGE_SIZE);
      if (response.code === RESULT_CODE.SUCCESS) {
        const result = response.data;
        setHistories(result.records || result.list || []);
        setTotal(result.total || 0);
        setPageNum(page);
      } else {
        toast.error(response.message || '获取搜索历史失败');
      }
    } catch (error) {
      console.error('获取搜索历史失败:', error);
      toast.error('获取搜索历史失败，请稍后重试');
    } finally {
      setLoading(false);
    }
  }, [user, router]);

  useEffect(() => {
    if (authLoading) return;
    loadHistories(1);
  }, [authLoading, loadHistories]);

  /** 恢复原始搜索会话：keyword + queryId + budget 必须与首次搜索一致。 */
  const restoreSearch = (item: HistoryItem) => {
    const params = new URLSearchParams({ keyword: item.msg });
    if (item.queryId) params.set('queryId', item.queryId);
    if (item.budget != null) params.set('budget', String(item.budget));
    router.push(`/search?${params.toString()}`);
  };

  /** 该搜索下已经分析过商品时，提供直接打开最近分析的快捷入口。 */
  const openLatestAnalysis = (item: HistoryItem) => {
    if (!item.queryId || !item.lastAnalyzedProductId) return;
    router.push(
      `/analyze?productId=${item.lastAnalyzedProductId}&queryId=${encodeURIComponent(item.queryId)}`,
    );
  };

  const handleRemoveHistory = async (historyId?: number) => {
    if (!historyId) {
      toast.error('无效的搜索记录ID');
      return;
    }
    try {
      const response = await removeHistory(historyId);
      if (response.code === RESULT_CODE.SUCCESS) {
        toast.success('已删除搜索记录');
        const nextPage = histories.length === 1 && pageNum > 1 ? pageNum - 1 : pageNum;
        loadHistories(nextPage);
      } else {
        toast.error(response.message || '删除搜索记录失败');
      }
    } catch (error) {
      console.error('删除搜索记录失败:', error);
      toast.error('删除搜索记录失败，请稍后重试');
    }
  };

  const handleClearAllHistory = async () => {
    if (!confirm('确定要清空所有搜索历史吗？此操作不可恢复，分析历史不受影响。')) return;
    try {
      const response = await clearAllHistory();
      if (response.code === RESULT_CODE.SUCCESS) {
        toast.success('已清空搜索历史');
        loadHistories(1);
      } else {
        toast.error(response.message || '清空搜索历史失败');
      }
    } catch (error) {
      console.error('清空搜索历史失败:', error);
      toast.error('清空搜索历史失败，请稍后重试');
    }
  };

  if (loading) {
    return (
      <div className="space-y-4">
        {[...Array(6)].map((_, idx) => (
          <Card key={idx}>
            <CardContent className="flex items-center justify-between p-4">
              <div className="flex items-center gap-4">
                <Skeleton className="h-10 w-10 rounded-full" />
                <div>
                  <Skeleton className="mb-2 h-5 w-40" />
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
    );
  }

  if (!histories.length) {
    return (
      <div className="py-12 text-center">
        <div className="mx-auto mb-4 flex h-24 w-24 items-center justify-center rounded-full bg-gray-100">
          <History className="h-12 w-12 text-gray-400" />
        </div>
        <h3 className="mb-2 text-xl font-medium text-gray-900">暂无搜索历史</h3>
        <p className="mb-6 text-gray-600">你还没有搜索记录，去搜索一些商品吧！</p>
        <Button onClick={() => router.push('/')}>去首页逛逛</Button>
      </div>
    );
  }

  return (
    <div>
      <div className="mb-4 flex justify-end">
        <Button variant="destructive" onClick={handleClearAllHistory} className="flex items-center gap-2">
          <AlertTriangle className="h-4 w-4" />
          清空搜索历史
        </Button>
      </div>

      <div className="space-y-4">
        {histories.map((item, index) => {
          const recordId = item.id || item.historyId;
          return (
            <Card key={recordId || index}>
              <CardContent className="flex items-center justify-between p-4">
                <div className="flex items-center gap-4">
                  <div className="flex h-10 w-10 items-center justify-center rounded-full bg-blue-100">
                    <Search className="h-5 w-5 text-blue-600" />
                  </div>
                  <div>
                    <div
                      className="cursor-pointer font-medium text-gray-900 transition-colors hover:text-[#1677ff]"
                      onClick={() => restoreSearch(item)}
                    >
                      <HoverPreview preview={item.msg}>
                        <span className="block max-w-[min(58vw,520px)] truncate">{item.msg}</span>
                      </HoverPreview>
                    </div>
                    <div className="flex items-center gap-1 text-sm text-gray-500">
                      <Clock className="h-4 w-4" />
                      {new Date(item.viewedAt).toLocaleString()}
                    </div>
                  </div>
                </div>
                <div className="flex gap-2">
                  <Button variant="outline" size="sm" onClick={() => restoreSearch(item)}>
                    <Search className="mr-1 h-4 w-4" />
                    恢复搜索
                  </Button>
                  {item.queryId && item.lastAnalyzedProductId ? (
                    <Button variant="outline" size="sm" onClick={() => openLatestAnalysis(item)}>
                      <Sparkles className="mr-1 h-4 w-4" />
                      查看最近分析
                    </Button>
                  ) : null}
                  <Button
                    variant="outline"
                    size="icon"
                    onClick={() => handleRemoveHistory(recordId)}
                    title="删除搜索记录"
                  >
                    <Trash2 className="h-4 w-4 text-red-500" />
                  </Button>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      <HistoryPagination pageNum={pageNum} totalPages={totalPages} onChange={loadHistories} />
    </div>
  );
}

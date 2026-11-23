'use client';

import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useRouter } from 'next/navigation';
import { Clock, History, Sparkles } from 'lucide-react';
import { Card, CardContent } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { HoverPreview } from '@/components/ui/hover-preview';
import { getAnalysisHistoryList } from '@/lib/api';
import { AnalysisHistoryItem } from '@/types/api';
import { useAuth } from '@/contexts/AuthContext';
import { RESULT_CODE } from '@/config/api';
import { toast } from 'sonner';
import { HistoryPagination } from './HistoryPagination';

const PAGE_SIZE = 10;

export function AnalysisHistoryTab() {
  const router = useRouter();
  const { user, isLoading: authLoading } = useAuth();
  const [items, setItems] = useState<AnalysisHistoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [pageNum, setPageNum] = useState(1);
  const [total, setTotal] = useState(0);
  const requestSeqRef = useRef(0);
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const loadAnalyses = useCallback(async (page: number) => {
    if (!user) {
      toast.error('请先登录');
      router.push('/login');
      return;
    }
    const requestSeq = ++requestSeqRef.current;
    setLoading(true);
    try {
      const response = await getAnalysisHistoryList(page, PAGE_SIZE);
      // 快速切页时丢弃过期响应，避免旧数据覆盖新列表。
      if (requestSeq !== requestSeqRef.current) return;
      if (response.code === RESULT_CODE.SUCCESS) {
        const result = response.data;
        setItems(result.records || result.list || []);
        setTotal(result.total || 0);
        setPageNum(page);
      } else {
        toast.error(response.message || '获取分析历史失败');
      }
    } catch (error) {
      if (requestSeq !== requestSeqRef.current) return;
      console.error('获取分析历史失败:', error);
      toast.error('获取分析历史失败，请稍后重试');
    } finally {
      if (requestSeq === requestSeqRef.current) {
        setLoading(false);
      }
    }
  }, [user, router]);

  useEffect(() => {
    if (authLoading) return;
    loadAnalyses(1);
  }, [authLoading, loadAnalyses]);

  /** 不带 budget：后端会恢复该「用户+商品+搜索」的最新快照并使用快照记录的预算。 */
  const openAnalysis = (item: AnalysisHistoryItem) => {
    if (!item.queryId) {
      toast.error('该分析对应的搜索上下文已失效，无法恢复');
      return;
    }
    router.push(
      `/analyze?productId=${item.productId}&queryId=${encodeURIComponent(item.queryId)}`,
    );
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
                  <Skeleton className="mb-2 h-5 w-48" />
                  <Skeleton className="h-4 w-64" />
                </div>
              </div>
              <Skeleton className="h-8 w-20 rounded" />
            </CardContent>
          </Card>
        ))}
      </div>
    );
  }

  if (!items.length) {
    return (
      <div className="py-12 text-center">
        <div className="mx-auto mb-4 flex h-24 w-24 items-center justify-center rounded-full bg-gray-100">
          <History className="h-12 w-12 text-gray-400" />
        </div>
        <h3 className="mb-2 text-xl font-medium text-gray-900">暂无分析历史</h3>
        <p className="mb-6 text-gray-600">完成一次商品深度分析后，会出现在这里。</p>
        <Button onClick={() => router.push('/')}>去首页搜索</Button>
      </div>
    );
  }

  return (
    <div>
      <div className="space-y-4">
        {items.map((item) => (
          <Card key={item.analysisId}>
            <CardContent className="flex items-center justify-between gap-4 p-4">
              <div className="flex min-w-0 items-start gap-4">
                <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-indigo-100">
                  <Sparkles className="h-5 w-5 text-indigo-600" />
                </div>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium text-gray-900">
                      {item.productName || `商品 #${item.productId}`}
                    </span>
                    {item.brand && <Badge variant="outline">{item.brand}</Badge>}
                    {item.category && <Badge variant="secondary">{item.category}</Badge>}
                    <Badge variant="outline">{item.ligouLevel || '未评分'}</Badge>
                  </div>
                  {item.summary && (
                    <HoverPreview preview={item.summary}>
                      <p className="mt-1 line-clamp-2 max-w-[min(58vw,560px)] text-sm leading-6 text-gray-500">
                        {item.summary}
                      </p>
                    </HoverPreview>
                  )}
                  <div className="mt-1 flex flex-wrap items-center gap-3 text-sm text-gray-500">
                    <span className="flex items-center gap-1">
                      <Clock className="h-4 w-4" />
                      {new Date(item.createdAt).toLocaleString()}
                    </span>
                    <span>理购值：{item.ligouValue == null ? '—' : item.ligouValue}</span>
                    <span>预算：{item.budget == null ? '未设置' : `¥${item.budget}`}</span>
                  </div>
                </div>
              </div>
              <Button variant="outline" size="sm" onClick={() => openAnalysis(item)}>
                <Sparkles className="mr-1 h-4 w-4" />
                查看分析
              </Button>
            </CardContent>
          </Card>
        ))}
      </div>

      <HistoryPagination pageNum={pageNum} totalPages={totalPages} onChange={loadAnalyses} />
    </div>
  );
}

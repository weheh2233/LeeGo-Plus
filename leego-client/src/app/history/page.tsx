'use client';

import React, { useState } from 'react';
import { MainLayout } from '@/components/layout/MainLayout';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { SearchHistoryTab } from '@/components/history/SearchHistoryTab';
import { AnalysisHistoryTab } from '@/components/history/AnalysisHistoryTab';

export default function HistoryPage() {
  const [tab, setTab] = useState<'search' | 'analysis'>('search');

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="mb-6 text-center">
          <h1 className="mb-2 text-3xl font-bold text-gray-900">历史记录</h1>
          <p className="text-gray-600">搜索历史可恢复原始搜索结果，分析历史可直接打开已有分析</p>
        </div>

        <Tabs
          value={tab}
          onValueChange={(value) => setTab(value as 'search' | 'analysis')}
          className="gap-6"
        >
          <TabsList className="mx-auto grid w-full max-w-sm grid-cols-2">
            <TabsTrigger value="search">搜索历史</TabsTrigger>
            <TabsTrigger value="analysis">分析历史</TabsTrigger>
          </TabsList>
          <TabsContent value="search">
            <SearchHistoryTab />
          </TabsContent>
          <TabsContent value="analysis">
            <AnalysisHistoryTab />
          </TabsContent>
        </Tabs>
      </div>
    </MainLayout>
  );
}

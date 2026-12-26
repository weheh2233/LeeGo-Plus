'use client';

import React, { Suspense, useEffect, useMemo, useRef, useState } from 'react';
import { useRouter, useSearchParams } from 'next/navigation';
import { AlertTriangle, ArrowLeft, CheckCircle2, Loader2, ShieldCheck, Sparkles, Store, Tag } from 'lucide-react';
import { MainLayout } from '@/components/layout/MainLayout';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Input } from '@/components/ui/input';
import { Skeleton } from '@/components/ui/skeleton';
import { analyzeProduct, analyzeRecommendedProduct, getExistingAnalysis, streamAnalyzeProduct } from '@/lib/api';
import { AnalysisFollowUp } from '@/components/analysis/AnalysisFollowUp';
import { AnalysisScoreGauge } from '@/components/analysis/AnalysisScoreGauge';
import { ProductAnalyzeResponse } from '@/types/api';
import { useAuth } from '@/contexts/AuthContext';
import { toast } from 'sonner';
import { RESULT_CODE } from '@/config/api';
import { HoverPreview } from '@/components/ui/hover-preview';

function price(value?: number | null) {
  return value === null || value === undefined ? '暂无' : `¥${value.toFixed(2)}`;
}

function score(value?: number | null) {
  return value === null || value === undefined ? '暂无' : value.toFixed(1);
}

function Panel({ title, icon, children, className = '', cream = false }: { title: string; icon: React.ReactNode; children: React.ReactNode; className?: string; cream?: boolean }) {
  return <section className={`flex flex-col rounded-[20px] border p-4 shadow-[0_14px_36px_rgba(58,65,120,0.07)] md:p-5 ${cream ? 'border-[#ede9df] bg-[#fffdf8]' : 'border-white/70 bg-white/90'} ${className}`}><div className="mb-3 flex items-center gap-2"><span className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600">{icon}</span><h2 className="text-sm font-semibold tracking-tight text-slate-950">{title}</h2></div>{children}</section>;
}

function AnalysisLoadingState({ recommended, currentStage }: { recommended: boolean; currentStage?: string | null }) {
  const stages = recommended
    ? ['正在理解你的推荐条件', '正在核对价格与平台信息', '正在检索商品证据', '正在计算理购值', '正在整理购买建议']
    : ['正在读取商品信息', '正在核对价格与平台信息', '正在检索商品证据', '正在计算理购值', '正在整理购买建议'];
  const [stageIndex, setStageIndex] = useState(0);
  const [stageOverride, setStageOverride] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setInterval(() => {
      setStageIndex((current) => (current + 1) % stages.length);
    }, 1700);
    return () => window.clearInterval(timer);
  }, [stages.length]);

  useEffect(() => {
    if (!currentStage) return;
    setStageOverride(currentStage);
    const timer = window.setTimeout(() => setStageOverride(null), 2200);
    return () => window.clearTimeout(timer);
  }, [currentStage]);

  return (
    <MainLayout showFooter={false}>
      <div className="min-h-[calc(100vh-72px)] bg-[#f7f8fc] px-4 py-10 sm:px-6 lg:px-8">
        <div className="mx-auto flex min-h-[min(620px,calc(100vh-150px))] w-full max-w-3xl items-center justify-center">
          <div className="w-full rounded-[28px] border border-indigo-100 bg-white/90 px-6 py-12 text-center shadow-[0_24px_70px_rgba(58,65,120,0.12)] sm:px-12">
            <div className="relative mx-auto flex h-24 w-24 items-center justify-center">
              <span className="absolute inset-0 rounded-full bg-indigo-100/80 animate-ping motion-reduce:animate-none" />
              <span className="absolute inset-2 rounded-full bg-gradient-to-br from-indigo-600 via-violet-600 to-cyan-500 shadow-lg shadow-indigo-200 animate-pulse motion-reduce:animate-none" />
              <Sparkles className="relative z-10 h-9 w-9 text-white" />
            </div>
            <p className="mt-8 text-xs font-semibold uppercase tracking-[0.24em] text-indigo-500">AI 商品决策</p>
            <h1 className="mt-3 text-xl font-bold tracking-tight text-slate-950 sm:text-2xl">{stageOverride || stages[stageIndex]}</h1>
            <div className="mt-5 flex items-center justify-center gap-2 text-sm text-slate-500">
              <Loader2 className="h-4 w-4 animate-spin text-indigo-600 motion-reduce:animate-none" />
              <span>分析完成后，结果会自动出现在这里</span>
            </div>
            <div className="mx-auto mt-8 flex max-w-xs gap-1.5" aria-label="分析进度">
              {stages.map((stage, index) => (
                <span key={stage} className={`h-1.5 flex-1 rounded-full transition-colors duration-500 ${index <= stageIndex ? 'bg-indigo-500' : 'bg-slate-100'}`} />
              ))}
            </div>
          </div>
        </div>
      </div>
    </MainLayout>
  );
}

function AnalyzePageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { user, isLoading: authLoading } = useAuth();
  const [analysis, setAnalysis] = useState<ProductAnalyzeResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [analysisError, setAnalysisError] = useState<string | null>(null);
  const [analysisStage, setAnalysisStage] = useState<string | null>(null);
  const requestedAnalysisKeyRef = useRef<string | null>(null);
  const productId = Number(searchParams.get('productId'));
  const queryId = searchParams.get('queryId') || '';
  const sessionId = searchParams.get('sessionId') || '';
  const historyAnalysisId = searchParams.get('analysisId') || '';
  const recommended = Boolean(sessionId);
  const budgetParam = searchParams.get('budget') || '';
  const urlBudget = budgetParam ? Number(budgetParam) : null;
  const hasUrlBudget = urlBudget !== null && Number.isFinite(urlBudget) && urlBudget > 0;
  // URL 未带预算时先让用户确认本次是否使用预算。
  const [budgetDecision, setBudgetDecision] = useState<'pending' | 'skip' | 'submit'>(hasUrlBudget || historyAnalysisId ? 'submit' : 'pending');
  const [budgetInput, setBudgetInput] = useState(hasUrlBudget ? String(urlBudget) : '');
  const [selectedBudget, setSelectedBudget] = useState<number | null>(hasUrlBudget ? urlBudget : null);

  useEffect(() => {
    if (budgetDecision === 'pending') {
      // 允许用户重新打开预算弹层后重新分析
      requestedAnalysisKeyRef.current = null;
      return;
    }
    if (authLoading) return;
    if (!user) { toast.error('请先登录'); router.push('/login'); return; }
    if (!historyAnalysisId && (!Number.isInteger(productId) || productId <= 0 || (!queryId && !sessionId))) { toast.error('分析参数不完整，请从搜索结果重新进入'); router.push('/'); return; }
    const analysisKey = historyAnalysisId
      ? `history:${historyAnalysisId}`
      : sessionId
      ? `recommendation:${sessionId}:${productId}`
      : `search:${queryId}:${productId}:${selectedBudget ?? 'none'}`;
    if (requestedAnalysisKeyRef.current === analysisKey) return;
    requestedAnalysisKeyRef.current = analysisKey;
    const isCurrentRequest = () => requestedAnalysisKeyRef.current === analysisKey;
    setLoading(true);
    setAnalysisError(null);
    setAnalysisStage(null);
    if (historyAnalysisId) {
      getExistingAnalysis(historyAnalysisId)
        .then((response) => {
          if (!isCurrentRequest()) return;
          if (response.code === RESULT_CODE.SUCCESS && response.data) {
            setAnalysis(response.data);
          } else {
            setAnalysisError(response.message || '历史分析读取失败');
          }
        })
        .catch((error) => {
          if (isCurrentRequest()) {
            setAnalysisError(error instanceof Error ? error.message : '历史分析读取失败');
          }
        })
        .finally(() => { if (isCurrentRequest()) setLoading(false); });
    } else if (sessionId) {
      analyzeRecommendedProduct(sessionId, productId)
        .then((response) => {
          if (!isCurrentRequest()) return;
          if (response.code === RESULT_CODE.SUCCESS && response.data) {
            setAnalysis(response.data);
            setLoading(false);
          }
          else { const message = response.message || '分析失败，请稍后重试'; setAnalysisError(message); toast.error(message); }
        })
        .catch((error) => {
          if (isCurrentRequest()) {
            console.error('推荐商品分析失败:', error);
            const message = error instanceof Error && error.message ? error.message : '推荐商品分析失败，请稍后重试';
            setAnalysisError(message);
            toast.error(message);
          }
        })
        .finally(() => { if (isCurrentRequest()) setLoading(false); });
    } else {
      let receivedResult = false;
      const analyzeRequest = {
        productId,
        queryId,
        ...(selectedBudget !== null && { budget: selectedBudget }),
      };
      streamAnalyzeProduct(analyzeRequest, ({ event: eventName, data }) => {
        if (!isCurrentRequest()) return;
        if (eventName === 'status' && typeof data.message === 'string') {
          setAnalysisStage(data.message);
        } else if (eventName === 'result') {
          const response = data as unknown as { code?: number; message?: string; data?: ProductAnalyzeResponse };
          if (response.code === RESULT_CODE.SUCCESS && response.data) {
            receivedResult = true;
            setAnalysis(response.data);
            setLoading(false);
          }
          else { const message = response.message || '分析失败，请稍后重试'; setAnalysisError(message); toast.error(message); }
        } else if (eventName === 'error') {
          const message = typeof data.message === 'string' ? data.message : '分析失败，请稍后重试';
          setAnalysisError(message);
          toast.error(message);
        }
      }).then(async () => {
        // 兼容旧后端或代理提前结束 SSE 的情况：若没有收到 result，复用同步接口补取快照。
        if (isCurrentRequest() && !receivedResult) {
          const fallback = await analyzeProduct(analyzeRequest);
          if (fallback.code === RESULT_CODE.SUCCESS && fallback.data) {
            setAnalysis(fallback.data);
            setLoading(false);
          }
          else throw new Error(fallback.message || '分析结果为空');
        }
      }).catch((error) => {
        if (isCurrentRequest()) { console.error('分析失败:', error); setAnalysisError('分析失败，请稍后重试'); toast.error('分析失败，请稍后重试'); }
      }).finally(() => { if (isCurrentRequest()) setLoading(false); });
    }
  }, [authLoading, productId, queryId, router, sessionId, historyAnalysisId, user, budgetDecision, selectedBudget]);

  const levelStyle = useMemo(() => {
    const level = analysis?.ligouLevel || '';
    if (level.includes('强烈') || level.includes('推荐')) return 'border-emerald-200 bg-emerald-50 text-emerald-700';
    if (level.includes('需要') || level.includes('谨慎')) return 'border-amber-200 bg-amber-50 text-amber-700';
    return 'border-indigo-200 bg-indigo-50 text-indigo-700';
  }, [analysis?.ligouLevel]);

  const handleBudgetConfirm = () => {
    const value = Number(budgetInput);
    if (!Number.isFinite(value) || value <= 0) {
      toast.error('请输入大于 0 的预算');
      return;
    }
    const params = new URLSearchParams(searchParams.toString());
    params.set('budget', String(value));
    router.replace(`/analyze?${params.toString()}`, { scroll: false });
  };

  const handleSkipBudget = () => {
    setSelectedBudget(null);
    setBudgetDecision('skip');
  };

  if (budgetDecision === 'pending') {
    return (
      <MainLayout showFooter={false}>
        <div className="flex min-h-[calc(100vh-72px)] items-center justify-center bg-[#f7f8fc] px-4 py-10">
          <div className="w-full max-w-lg rounded-[24px] border border-indigo-100 bg-white p-8 text-center shadow-[0_20px_60px_rgba(58,65,120,0.1)]">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-indigo-50 text-indigo-600"><ShieldCheck className="h-6 w-6" /></div>
            <h1 className="mt-4 text-lg font-semibold text-slate-950">开始深度分析前，先确认预算</h1>
            <p className="mt-2 text-sm leading-6 text-slate-500">未填写预算时，不会计算理购值和等级，只展示实用价值、市场表现、风险与建议。</p>
            <p className="mt-1 text-xs leading-5 text-slate-400">预算只影响本次分析，不改变搜索结果排序。</p>
            <div className="mt-5 flex items-center gap-2">
              <Input
                type="number"
                inputMode="decimal"
                min="0"
                step="0.01"
                placeholder="预算金额"
                value={budgetInput}
                onChange={(event) => setBudgetInput(event.target.value)}
                className="h-10 text-right"
              />
              <Button type="button" className="h-10 whitespace-nowrap" onClick={handleBudgetConfirm}>按预算分析</Button>
            </div>
            <button type="button" className="mt-4 text-xs font-medium text-slate-500 underline-offset-4 hover:text-indigo-700 hover:underline" onClick={handleSkipBudget}>不填预算，直接分析</button>
          </div>
        </div>
      </MainLayout>
    );
  }

  if (loading) return <AnalysisLoadingState recommended={recommended} currentStage={analysisStage} />;
  if (analysisError || !analysis) {
    return (
      <MainLayout showFooter={false}>
        <div className="flex min-h-[calc(100vh-72px)] items-center justify-center bg-[#f7f8fc] px-4 py-10">
          <div className="w-full max-w-md rounded-[24px] border border-rose-100 bg-white p-8 text-center shadow-[0_20px_60px_rgba(58,65,120,0.1)]">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-rose-50 text-rose-600"><AlertTriangle className="h-6 w-6" /></div>
            <h1 className="mt-4 text-lg font-semibold text-slate-950">这次分析没有完成</h1>
            <p className="mt-2 text-sm leading-6 text-slate-500">{analysisError || '暂时没有拿到分析结果，请返回后重试。'}</p>
            <Button type="button" className="mt-6" onClick={() => router.back()}><ArrowLeft />返回上一页</Button>
          </div>
        </div>
      </MainLayout>
    );
  }

  const hasScore = analysis.ligouValue !== null && analysis.ligouValue !== undefined;
  const statusLabel = analysis.scoreMode === 'NO_BUDGET' ? '无预算模式' : analysis.scoreMode === 'NO_PRICE' ? '无在售报价' : '完整评分';
  const risks = analysis.risks || [];

  return <MainLayout showFooter={false}>
    <div className="min-h-screen bg-[#f7f8fc]">
      <div className="mx-auto w-full max-w-[1840px] px-4 pb-8 pt-4 sm:px-6 lg:px-8">
        <button type="button" onClick={() => router.back()} className="mb-4 inline-flex items-center gap-2 text-xs font-medium text-slate-500 transition hover:text-indigo-700"><ArrowLeft className="h-4 w-4" />{historyAnalysisId ? '返回历史记录' : '返回搜索结果'}</button>
        <header className="mb-5 flex flex-wrap items-end justify-between gap-3"><div><div className="mb-2 flex items-center gap-2 text-[11px] font-semibold uppercase tracking-[0.18em] text-indigo-600"><Sparkles className="h-3.5 w-3.5" />AI 商品决策</div><h1 className="max-w-4xl text-2xl font-bold tracking-[-0.035em] text-slate-950 sm:text-3xl">{analysis.productName}</h1><p className="mt-2 max-w-3xl text-sm leading-6 text-slate-600">从价格、实用价值、市场表现和风险证据出发，给你一份可以直接做决定的分析。</p></div><div className="flex flex-wrap gap-1.5"><Badge className={`rounded-full border px-2.5 py-1 text-xs ${levelStyle}`}>{analysis.ligouLevel || statusLabel}</Badge>{analysis.brand && <Badge variant="outline" className="rounded-full border-violet-200 bg-white/80 px-2.5 py-1 text-xs text-violet-700"><Tag className="mr-1 h-3 w-3" />{analysis.brand}</Badge>}{analysis.category && <Badge variant="outline" className="rounded-full border-cyan-200 bg-white/80 px-2.5 py-1 text-xs text-cyan-700">{analysis.category}</Badge>}</div></header>

        <div className="rounded-[28px] border-2 border-slate-900/10 bg-white/55 p-3 shadow-[0_20px_60px_rgba(58,65,120,0.1)] backdrop-blur sm:p-4 lg:p-5">
        <div className="grid grid-cols-12 gap-3 grid-rows-[minmax(190px,auto)_minmax(130px,auto)_minmax(120px,auto)_minmax(72px,auto)]">
          <Panel title="商品分析" icon={<Sparkles className="h-4 w-4" />} className="min-h-[320px] col-start-1 col-span-4 row-start-1 row-span-2"><HoverPreview preview={analysis.summary || '暂无结论'} variant="reading" title="商品分析全文"><p className="line-clamp-[5] text-base font-semibold leading-7 tracking-[-0.01em] text-slate-950">{analysis.summary || '暂无结论'}</p></HoverPreview><div className="mt-auto pt-3 grid grid-cols-2 gap-2 sm:grid-cols-3"><div className="rounded-xl bg-rose-50 p-2.5"><p className="text-xs text-rose-500">当前最低价</p><p className="mt-1 text-base font-bold text-rose-600">{price(analysis.minPrice)}</p></div><div className="rounded-xl bg-indigo-50 p-2.5"><p className="text-xs text-indigo-500">预算上限</p><p className="mt-1 text-base font-bold text-indigo-700">{analysis.budget == null ? '未设置' : price(analysis.budget)}</p></div><div className="rounded-xl bg-cyan-50 p-2.5"><p className="text-xs text-cyan-600">评分模式</p><p className="mt-1 text-sm font-bold text-cyan-700">{statusLabel}</p></div></div></Panel>

          <Panel title="理购值" icon={<ShieldCheck className="h-4 w-4" />} cream={hasScore} className="h-[300px] col-start-5 col-span-5 row-start-1">
            <div className="flex min-h-0 min-w-0 flex-1 flex-col justify-center px-1">
              {hasScore ? (
                <AnalysisScoreGauge value={analysis.ligouValue as number} level={analysis.ligouLevel} budget={analysis.budget} minPrice={analysis.minPrice} marketScore={analysis.marketPerformanceScore} />
              ) : (
                <div className="text-center">
                  <p className="text-base font-semibold text-slate-800">暂不显示理购值</p>
                  <p className="mt-2 text-xs leading-5 text-slate-500">{statusLabel}</p>
                </div>
              )}
            </div>
          </Panel>

          <Panel title="先看风险" icon={<AlertTriangle className="h-4 w-4" />} className="min-h-[320px] border-rose-100 bg-gradient-to-br from-rose-50 to-white col-start-10 col-span-3 row-start-1 row-span-2">
            <div className="space-y-2">
              {risks.length ? risks.slice(0, 3).map((risk, index) => (
                <HoverPreview key={risk} preview={risk} variant="detail" title={`风险提示 ${index + 1}`} tone="rose" className="rounded-xl border border-rose-100 bg-white/80 p-2.5">
                  <p className="line-clamp-2 text-sm font-medium leading-6 text-rose-800">{risk}</p>
                </HoverPreview>
              )) : <div className="rounded-xl border border-emerald-100 bg-emerald-50 p-3 text-sm leading-6 text-emerald-800">当前没有识别到明显消费风险。</div>}
              {analysis.legalWarning && (
                <HoverPreview preview={analysis.legalWarning} variant="detail" title="法规提醒" tone="rose" className="border-t border-rose-200 pt-2 text-xs leading-5 text-rose-700">
                  <span className="line-clamp-2">{analysis.legalWarning}</span>
                </HoverPreview>
              )}
            </div>
          </Panel>

          <Panel title="平台价格" icon={<Store className="h-4 w-4" />} className="min-h-[170px] col-start-1 col-span-4 row-start-3"><div className="divide-y divide-slate-100">{analysis.platforms?.length ? analysis.platforms.slice(0, 4).map((platform) => <div key={`${platform.platformId}-${platform.shopName}`} className="flex items-center justify-between gap-4 py-2 first:pt-0"><HoverPreview preview={platform.shopName} className="min-w-0"><p className="max-w-[180px] truncate text-sm font-medium text-slate-800">{platform.shopName}</p><p className="mt-0.5 text-xs text-slate-400">平台 {platform.platformId}</p></HoverPreview><p className="font-mono text-lg font-bold text-rose-600">{price(platform.price)}</p></div>) : <p className="text-sm text-slate-400">暂无可展示的平台报价</p>}</div></Panel>

          <Panel title="分项评分" icon={<CheckCircle2 className="h-4 w-4" />} className="col-start-5 col-span-5 row-start-2"><div className="grid grid-cols-3 gap-2">{[['实用价值', analysis.utilityScore], ['预算适配', analysis.marketFitScore], ['市场表现', analysis.marketPerformanceScore], ['基础分 Lgo', analysis.baseScore], ['价格系数 K', analysis.priceCoefficient], ['最终理购值', analysis.ligouValue]].map(([label, value], index) => <div key={label} className={`rounded-xl p-2.5 transition-all duration-200 ease-out hover:scale-[1.06] hover:shadow-[0_8px_22px_rgba(58,65,120,0.14)] hover:ring-1 hover:ring-slate-900/5 ${['bg-violet-50', 'bg-amber-50', 'bg-cyan-50', 'bg-blue-50', 'bg-rose-50', 'bg-emerald-50'][index]}`}><p className="text-xs text-slate-500">{label}</p><p className="mt-0.5 font-mono text-lg font-bold text-slate-900">{score(value as number | null | undefined)}</p></div>)}</div></Panel>

          <Panel title="证据与缺口" icon={<ShieldCheck className="h-4 w-4" />} className="min-h-[170px] col-start-5 col-span-5 row-start-3">
            <div className="space-y-2">
              {analysis.usedEvidence?.length ? analysis.usedEvidence.slice(0, 2).map((item) => (
                <HoverPreview key={item.evidenceId} preview={item.content} variant="detail" title={item.title || '证据原文'} tone="indigo" className="border-l-2 border-indigo-400 pl-2">
                  <p className="mt-0.5 text-sm font-medium text-slate-800">{item.title}</p>
                  <p className="mt-0.5 line-clamp-1 text-xs leading-5 text-slate-500">{item.content}</p>
                  <p className="mt-0.5 text-[11px] leading-4 text-slate-400">{item.sourceFile ? `原文 ${item.sourceFile}${item.chunkIndex ? ` 第 ${item.chunkIndex} 块` : ''}` : item.evidenceId}{item.sourceUrl ? <> · <a className="underline" href={item.sourceUrl} target="_blank" rel="noreferrer">来源</a></> : null}</p>
                </HoverPreview>
              )) : <p className="text-sm text-slate-400">暂无已采用证据</p>}
              <HoverPreview preview={analysis.missingEvidence?.join('；') || '暂无'} variant="detail" title="资料缺口" tone="slate" className="border-t border-slate-100 pt-2 text-xs leading-5 text-slate-500">
                <span className="line-clamp-1">资料缺口：{analysis.missingEvidence?.join('；') || '暂无'}</span>
              </HoverPreview>
            </div>
          </Panel>

          <Panel title="替代方案" icon={<Tag className="h-4 w-4" />} className="min-h-[170px] col-start-10 col-span-3 row-start-3">
            <div className="space-y-2">
              <HoverPreview preview={analysis.zeroCostAlternative || '暂无'} variant="detail" title="零成本替代" tone="amber" className="rounded-xl bg-amber-50 p-2.5">
                <p className="text-xs font-medium text-amber-600">零成本替代</p>
                <p className="mt-0.5 line-clamp-2 text-sm leading-5 text-amber-900">{analysis.zeroCostAlternative || '暂无'}</p>
              </HoverPreview>
              <HoverPreview preview={analysis.alternatives?.join('；') || '暂无'} variant="detail" title="其他替代" tone="slate" className="rounded-xl bg-slate-50 p-2.5">
                <p className="text-xs font-medium text-slate-500">其他替代</p>
                <p className="mt-0.5 line-clamp-2 text-sm leading-5 text-slate-700">{analysis.alternatives?.join('；') || '暂无'}</p>
              </HoverPreview>
            </div>
          </Panel>

        </div>
        <AnalysisFollowUp analysisId={analysis.analysisId} analysisContext={{ productName: analysis.productName, score: analysis.ligouValue, summary: analysis.summary, risks }} />
        </div>
      </div>
    </div>
  </MainLayout>;
}

function AnalyzePageRoute() {
  const searchParams = useSearchParams();
  return <AnalyzePageContent key={searchParams.toString()} />;
}

export default function AnalyzePage() { return <Suspense fallback={<MainLayout showFooter={false}><div className="mx-auto max-w-7xl px-5 py-8"><Skeleton className="h-8 w-56" /></div></MainLayout>}><AnalyzePageRoute /></Suspense>; }

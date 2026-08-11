'use client';

import React, { Suspense, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { CheckCircle2, MessageCircle, Sparkles, TrendingUp } from "lucide-react";
import { analyzeProduct } from "@/lib/api";
import { ProductAnalyzeResponse } from "@/types/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import CircularProgress from "@/components/ui/CircularProgress";

function formatNumber(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return "暂无";
  }
  return value.toFixed(2);
}

function AnalysisSection({
  title,
  items,
}: {
  title: string;
  items: { label: string; value: React.ReactNode }[];
}) {
  return (
    <section className="rounded-lg border border-gray-200 bg-white p-4">
      <h3 className="mb-3 text-sm font-semibold text-gray-900">{title}</h3>
      <div className="grid gap-3 md:grid-cols-2">
        {items.map((item) => (
          <div key={item.label} className="rounded-md bg-gray-50 p-3">
            <div className="text-xs text-gray-500">{item.label}</div>
            <div className="mt-1 text-sm text-gray-900">{item.value}</div>
          </div>
        ))}
      </div>
    </section>
  );
}

function ScorePill({ value }: { value?: number | null }) {
  if (value === null || value === undefined) {
    return <Badge variant="outline">暂无</Badge>;
  }
  return <Badge variant="secondary">{value.toFixed(1)}</Badge>;
}

function AnalyzePageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { user, isLoading: authLoading } = useAuth();
  const [analysis, setAnalysis] = useState<ProductAnalyzeResponse | null>(null);
  const [loading, setLoading] = useState(true);

  const productId = Number(searchParams.get("productId"));
  const queryId = searchParams.get("queryId") || "";

  useEffect(() => {
    if (authLoading) {
      return;
    }
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }
    if (!Number.isInteger(productId) || productId <= 0 || !queryId) {
      toast.error("分析参数不完整，请从搜索结果重新进入");
      router.push("/");
      return;
    }

    let cancelled = false;
    setLoading(true);

    analyzeProduct({ productId, queryId })
      .then((response) => {
        if (cancelled) {
          return;
        }
        if (response.code === 200 || response.code === 0) {
          setAnalysis(response.data);
        } else {
          toast.error(response.message || "分析失败");
        }
      })
      .catch((error) => {
        if (!cancelled) {
          console.error("分析失败:", error);
          toast.error("分析失败，请稍后重试");
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [authLoading, productId, queryId, router, user]);

  const levelColor = useMemo(() => {
    const level = analysis?.ligouLevel || "";
    if (level.includes("强烈") || level.includes("推荐")) {
      return "text-emerald-600 bg-emerald-50";
    }
    if (level.includes("需要") || level.includes("谨慎")) {
      return "text-amber-600 bg-amber-50";
    }
    if (analysis?.scoreMode === "NO_BUDGET") {
      return "text-sky-600 bg-sky-50";
    }
    return "text-gray-600 bg-gray-100";
  }, [analysis?.ligouLevel, analysis?.scoreMode]);

  if (loading || !analysis) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">AI深度分析</h1>
            <p className="text-gray-600">正在分析商品，请稍候...</p>
          </div>
          <Card className="mx-auto max-w-4xl">
            <CardHeader>
              <CardTitle><Skeleton className="h-6 w-3/4" /></CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <Skeleton className="h-8 w-32" />
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-4 w-5/6" />
            </CardContent>
          </Card>
        </div>
      </MainLayout>
    );
  }

  const hasFinalScore = analysis.ligouValue !== null && analysis.ligouValue !== undefined;
  const statusLabel = analysis.scoreMode === "NO_BUDGET"
    ? "无预算模式"
    : analysis.scoreMode === "NO_PRICE"
      ? "无在售报价"
      : "完整评分";

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="mb-6 flex flex-wrap items-center gap-3">
          <h1 className="text-3xl font-bold text-gray-900">AI深度分析</h1>
          <Badge className={levelColor}>{analysis.ligouLevel || statusLabel}</Badge>
          <Badge variant="outline">{statusLabel}</Badge>
          {analysis.brand && <Badge variant="outline">{analysis.brand}</Badge>}
          {analysis.category && <Badge variant="outline">{analysis.category}</Badge>}
        </div>

        <div className="grid gap-8 lg:grid-cols-[1.1fr_0.9fr]">
          <div className="space-y-6">
            <Card>
              <CardHeader>
                <CardTitle>{analysis.productName}</CardTitle>
              </CardHeader>
              <CardContent className="space-y-4">
                <div className="grid gap-3 md:grid-cols-3">
                  <div className="rounded-md bg-gray-50 p-3">
                    <div className="text-xs text-gray-500">最低在售价</div>
                    <div className="mt-1 text-lg font-semibold text-red-500">
                      ¥{formatNumber(analysis.minPrice)}
                    </div>
                  </div>
                  <div className="rounded-md bg-gray-50 p-3">
                    <div className="text-xs text-gray-500">预算</div>
                    <div className="mt-1 text-lg font-semibold text-gray-900">
                      {formatNumber(analysis.budget)}
                    </div>
                  </div>
                  <div className="rounded-md bg-gray-50 p-3">
                    <div className="text-xs text-gray-500">评分模式</div>
                    <div className="mt-1 text-lg font-semibold text-gray-900">
                      {analysis.scoreMode || "暂无"}
                    </div>
                  </div>
                </div>

                <div>
                  <h3 className="mb-2 flex items-center gap-2 font-medium text-gray-900">
                    <TrendingUp className="h-5 w-5 text-[#1677ff]" />
                    当前结论
                  </h3>
                  <p className="whitespace-pre-wrap leading-relaxed text-gray-700">
                    {analysis.summary || "暂无结论"}
                  </p>
                </div>
              </CardContent>
            </Card>

            <AnalysisSection
              title="分项评分"
              items={[
                { label: "U 核心实用价值", value: <ScorePill value={analysis.utilityScore} /> },
                { label: "M 预算适配", value: <ScorePill value={analysis.marketFitScore} /> },
                { label: "W 市场表现", value: <ScorePill value={analysis.marketPerformanceScore} /> },
                { label: "Lgo", value: <ScorePill value={analysis.baseScore} /> },
                { label: "价格系数 K", value: <ScorePill value={analysis.priceCoefficient} /> },
                { label: "最终理购值", value: <ScorePill value={analysis.ligouValue} /> },
              ]}
            />

            <AnalysisSection
              title="证据与缺口"
              items={[
                {
                  label: "已采用证据",
                  value: analysis.usedEvidence && analysis.usedEvidence.length > 0
                    ? analysis.usedEvidence.map((item) => (
                        <div key={item.evidenceId} className="mb-2 rounded border border-gray-200 bg-white p-2">
                          <div className="text-xs text-gray-500">{item.evidenceId} · {item.scope}</div>
                          <div className="font-medium">{item.title}</div>
                          <div className="mt-1 text-xs text-gray-600">{item.content}</div>
                        </div>
                      ))
                    : "暂无已采用证据",
                },
                {
                  label: "资料缺口",
                  value: analysis.missingEvidence && analysis.missingEvidence.length > 0
                    ? analysis.missingEvidence.join("；")
                    : "暂无",
                },
                {
                  label: "风险提示",
                  value: analysis.risks && analysis.risks.length > 0
                    ? analysis.risks.join("；")
                    : "暂无",
                },
                {
                  label: "法律警示",
                  value: analysis.legalWarning || "暂无",
                },
              ]}
            />

            <AnalysisSection
              title="替代方案"
              items={[
                {
                  label: "零成本替代",
                  value: analysis.zeroCostAlternative || "暂无",
                },
                {
                  label: "其他替代",
                  value: analysis.alternatives && analysis.alternatives.length > 0
                    ? analysis.alternatives.join("；")
                    : "暂无",
                },
                {
                  label: "文化底蕴",
                  value: analysis.culturalHeritage || "暂无",
                },
                {
                  label: "商品归属",
                  value: `productId: ${analysis.productId}`,
                },
              ]}
            />
          </div>

          <div className="space-y-6">
            <Card>
              <CardHeader>
                <CardTitle>价格概览</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                {analysis.platforms && analysis.platforms.length > 0 ? (
                  analysis.platforms.map((platform) => (
                    <div
                      key={`${platform.platformId}-${platform.shopName}`}
                      className="flex items-center justify-between border-b border-gray-100 pb-2"
                    >
                      <div>
                        <div className="font-medium text-gray-900">{platform.shopName}</div>
                        <div className="text-xs text-gray-500">平台 {platform.platformId}</div>
                      </div>
                      <div className="font-semibold text-gray-900">
                        {platform.price === null || platform.price === undefined ? "暂无" : `¥${platform.price.toFixed(2)}`}
                      </div>
                    </div>
                  ))
                ) : (
                  <p className="text-sm text-gray-500">暂无可展示的平台报价</p>
                )}
              </CardContent>
            </Card>

            {hasFinalScore ? (
              <Card>
                <CardHeader>
                  <CardTitle>最终理购值</CardTitle>
                </CardHeader>
                <CardContent className="flex flex-col items-center justify-center pb-8">
                  <CircularProgress
                    value={analysis.ligouValue as number}
                    size={360}
                    strokeWidth={20}
                    label="理购值"
                    labelClassName="text-3xl font-bold mt-2"
                    valueClassName="text-6xl font-bold"
                    animateFill={true}
                  />
                  <div className="mt-4 flex items-center gap-2 text-emerald-600">
                    <CheckCircle2 className="h-5 w-5" />
                    <span>评分由后端返回，前端不自行计算</span>
                  </div>
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardHeader>
                  <CardTitle>最终理购值</CardTitle>
                </CardHeader>
                <CardContent className="space-y-3">
                  <div className="rounded-md border border-sky-100 bg-sky-50 p-4 text-sm text-sky-700">
                    当前为 {statusLabel}，因此不展示最终理购值圆环。
                  </div>
                  <div className="text-sm text-gray-600">
                    U、价格判断、风险与证据仍然会正常展示。
                  </div>
                </CardContent>
              </Card>
            )}

            <Card>
              <CardHeader>
                <CardTitle>操作</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                <Button
                  variant="outline"
                  className="w-full"
                  onClick={() => router.push("/feedback")}
                >
                  <MessageCircle className="mr-2 h-4 w-4" />
                  反馈问题
                </Button>
                <Button className="w-full" variant="outline" disabled>
                  <Sparkles className="mr-2 h-4 w-4" />
                  VIP 继续追问（后续开放）
                </Button>
              </CardContent>
            </Card>
          </div>
        </div>
      </div>
    </MainLayout>
  );
}

export default function AnalyzePage() {
  return (
    <Suspense fallback={
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <h1 className="text-3xl font-bold text-gray-900">AI深度分析</h1>
        </div>
      </MainLayout>
    }>
      <AnalyzePageContent />
    </Suspense>
  );
}

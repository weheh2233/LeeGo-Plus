'use client';

import React, { Suspense, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { AlertTriangle, CheckCircle2, MessageCircle, Sparkles, TrendingUp } from "lucide-react";
import { analyzeProduct } from "@/lib/api";
import { ProductAnalyzeResponse } from "@/types/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import CircularProgress from "@/components/ui/CircularProgress";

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

  if (loading || !analysis) {
    return (
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">AI深度分析</h1>
            <p className="text-gray-600">正在分析商品，请稍候...</p>
          </div>
          <Card className="max-w-4xl mx-auto">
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

  const recommendationColor = analysis.ligouLevel.includes("推荐")
    ? "text-emerald-600 bg-emerald-50"
    : "text-amber-600 bg-amber-50";

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="flex flex-col lg:flex-row gap-8 items-start">
          <div className="w-full lg:w-1/2">
            <Card>
              <CardHeader>
                <CardTitle>{analysis.productName}</CardTitle>
                <CardContent className="px-0 pt-3 flex flex-wrap items-center gap-3">
                  <span className="text-red-500 text-2xl font-bold">
                    ¥{analysis.minPrice.toFixed(2)}
                  </span>
                  <Badge className={recommendationColor}>{analysis.ligouLevel}</Badge>
                  {analysis.brand && <Badge variant="outline">{analysis.brand}</Badge>}
                  {analysis.category && <Badge variant="outline">{analysis.category}</Badge>}
                </CardContent>
              </CardHeader>
              <CardContent>
                <div className="mb-6">
                  <h3 className="font-medium text-gray-900 mb-2 flex items-center gap-2">
                    <TrendingUp className="w-5 h-5 text-[#1677ff]" />
                    当前结论
                  </h3>
                  <p className="text-gray-700 leading-relaxed">{analysis.summary}</p>
                </div>

                <div className="mb-6">
                  <h3 className="font-medium text-gray-900 mb-3">平台报价</h3>
                  <div className="space-y-2">
                    {analysis.platforms.map((platform) => (
                      <div
                        key={`${platform.platformId}-${platform.shopName}`}
                        className="flex items-center justify-between border-b border-gray-100 pb-2"
                      >
                        <span className="text-gray-600">{platform.shopName}</span>
                        <span className="font-semibold">¥{platform.price.toFixed(2)}</span>
                      </div>
                    ))}
                    {analysis.platforms.length === 0 && (
                      <p className="text-gray-500">暂无可展示的平台报价</p>
                    )}
                  </div>
                </div>

                <div className="rounded-lg border border-amber-100 bg-amber-50 p-4">
                  <h3 className="font-medium text-amber-800 mb-2 flex items-center gap-2">
                    <AlertTriangle className="w-5 h-5" />
                    当前阶段说明
                  </h3>
                  <p className="text-sm text-amber-700">
                    这是第一阶段的契约联调结果。证据检索、分项评分和模型解释将在后续链路中接入。
                  </p>
                </div>

                <div className="mt-6 pt-4 border-t border-gray-200">
                  <Button
                    variant="outline"
                    className="w-full"
                    onClick={() => router.push("/feedback")}
                  >
                    <MessageCircle className="w-4 h-4 mr-2" />
                    反馈问题
                  </Button>
                </div>
              </CardContent>
            </Card>
          </div>

          <div className="w-full lg:w-1/2 flex flex-col items-center justify-center">
            <CircularProgress
              value={analysis.ligouValue}
              size={420}
              strokeWidth={22}
              label="理购值"
              labelClassName="text-4xl font-bold mt-2"
              valueClassName="text-7xl font-bold"
              animateFill={true}
            />
            <div className="mt-4 flex items-center gap-2 text-emerald-600">
              <CheckCircle2 className="w-5 h-5" />
              <span>评分由后端返回，前端不自行计算</span>
            </div>
            <Button className="mt-6" variant="outline" disabled>
              <Sparkles className="w-4 h-4 mr-2" />
              VIP 继续追问（规划中）
            </Button>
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

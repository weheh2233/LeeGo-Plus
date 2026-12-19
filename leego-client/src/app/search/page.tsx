'use client';

import React, { useState, useEffect, useCallback, useRef } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Search, ShoppingCart, Star, TrendingDown, TrendingUp, ExternalLink, RefreshCw } from "lucide-react";
import { searchProducts, addFavorite, getFavoriteList } from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "sonner";
import { Product, PlatformPrice } from '@/types/api';
import { Suspense } from 'react';
import { HoverPreview } from "@/components/ui/hover-preview";
import { RESULT_CODE } from '@/config/api';

const SEARCH_CACHE_TTL_MS = 5 * 60 * 1000;

type CachedSearch = {
  queryId: string;
  products: Product[];
  pageNum: number;
  pageSize: number;
  total: number;
  hasMore: boolean;
  savedAt: number;
};

function searchCacheKey(userKey: string, keyword: string, budget: string) {
  return `leego_search:${userKey}:${keyword}|${budget}`;
}

function readSearchCache(userKey: string, keyword: string, budget: string): CachedSearch | null {
  if (typeof window === 'undefined') return null;
  try {
    const key = searchCacheKey(userKey, keyword, budget);
    const raw = window.sessionStorage.getItem(key);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CachedSearch;
    if (!parsed || !parsed.queryId || !Array.isArray(parsed.products)) return null;
    if (Date.now() - (parsed.savedAt || 0) > SEARCH_CACHE_TTL_MS) {
      window.sessionStorage.removeItem(key);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

function writeSearchCache(userKey: string, keyword: string, budget: string, value: CachedSearch) {
  if (typeof window === 'undefined') return;
  try {
    window.sessionStorage.setItem(
      searchCacheKey(userKey, keyword, budget),
      JSON.stringify(value),
    );
  } catch {
    // 缓存失败不影响搜索结果展示
  }
}

// 内部组件，使用 useSearchParams
function SearchPageContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const keyword = searchParams.get("keyword") || "";
  const budgetParam = searchParams.get("budget") || "";
  const queryIdParam = searchParams.get("queryId") || "";
  const analyzeProductId = searchParams.get("analyze") || "";
  const [products, setProducts] = useState<Product[]>([]);
  const [queryId, setQueryId] = useState<string>("");
  const [loading, setLoading] = useState(true);
  /** 换一批期间的独立状态：保留当前列表，只禁用按钮，避免整页闪成骨架屏。 */
  const [paging, setPaging] = useState(false);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(3);
  const [total, setTotal] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [favoriteIds, setFavoriteIds] = useState<number[]>([]);
  const { user, isLoading: authLoading } = useAuth();
  const userKey = user?.userId != null ? String(user.userId) : 'guest';
  const abortControllerRef = useRef<AbortController | null>(null);
  /** 首次搜索返回的 queryId，换一批时复用；放 ref 是为了不进入 performSearch 依赖导致重复请求。 */
  const queryIdRef = useRef<string>("");
  /** 当前用户+关键词+预算是否已经处理过，避免 URL 写入 queryId 后重复请求。 */
  const loadedKeyRef = useRef<string>("");
  /** 上一次的用户标识，用于换账号时丢弃上一个人的 queryId。 */
  const prevUserKeyRef = useRef<string | null>(null);
  /** 已经处理过的待分析商品，避免结果刷新时重复跳转。 */
  const analyzeHandledRef = useRef("");

  const restoreSearchCache = useCallback((cached: CachedSearch) => {
    queryIdRef.current = cached.queryId;
    setQueryId(cached.queryId);
    setProducts(cached.products);
    setPageNum(cached.pageNum);
    setPageSize(cached.pageSize);
    setTotal(cached.total);
    setHasMore(cached.hasMore);
    setLoading(false);
  }, []);

  const syncQueryIdToUrl = useCallback((nextQueryId: string) => {
    const params = new URLSearchParams({ keyword });
    if (budgetParam) params.set('budget', budgetParam);
    params.set('queryId', nextQueryId);
    router.replace(`/search?${params.toString()}`, { scroll: false });
  }, [budgetParam, keyword, router]);

  const loadFavoriteIds = useCallback(async () => {
    if (!user) {
      setFavoriteIds([]);
      return;
    }
    try {
      const response = await getFavoriteList(1, 200);
      if (response.code === RESULT_CODE.SUCCESS) {
        const favorites = response.data?.records || response.data?.list || [];
        setFavoriteIds(favorites.map((item) => item.productId));
      }
    } catch {
      // 收藏状态标记加载失败不影响搜索结果展示。
    }
  }, [user]);

  /** targetPage 为 1 表示新搜索，大于 1 表示在首次搜索的会话内换一批。 */
  const performSearch = useCallback(async (targetPage: number) => {
    if (!keyword) return;

    // 如果有正在进行的请求，取消它
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }

    // 创建新的AbortController
    const controller = new AbortController();
    abortControllerRef.current = controller;

    if (targetPage > 1) {
      setPaging(true);
    } else {
      setLoading(true);
    }
    try {
      // 换一批必须带上首次搜索返回的 queryId，后端据此取回原始排序列表再切页。
      const effectiveQueryId = queryIdRef.current;
      // 构建请求数据，符合API文档中的ProductSearchRequest格式
      const requestData = {
        keyword,
        ...(effectiveQueryId && { queryId: effectiveQueryId }),
        ...(budgetParam && { budget: parseFloat(budgetParam) }),  // 只有在budgetParam存在时才添加
        pageNum: targetPage,
      };

      const response = await searchProducts(requestData, controller.signal);

      // 检查请求是否被取消
      if (!controller.signal.aborted) {
        if (response.code === RESULT_CODE.SUCCESS) {
          const nextProducts = response.data.list || [];
          queryIdRef.current = response.data.queryId || "";
          setQueryId(queryIdRef.current);
          setProducts(nextProducts);
          setPageNum(response.data.pageNum ?? targetPage);
          setPageSize(response.data.pageSize ?? 3);
          setTotal(response.data.total ?? 0);
          setHasMore(Boolean(response.data.hasMore));
          if (targetPage === 1 && queryIdRef.current) {
            writeSearchCache(userKey, keyword, budgetParam, {
              queryId: queryIdRef.current,
              products: nextProducts,
              pageNum: response.data.pageNum ?? targetPage,
              pageSize: response.data.pageSize ?? 3,
              total: response.data.total ?? 0,
              hasMore: Boolean(response.data.hasMore),
              savedAt: Date.now(),
            });
            // 把 queryId 写进 URL，返回/刷新时可以恢复同一个搜索会话。
            syncQueryIdToUrl(queryIdRef.current);
          }
        } else {
          toast.error(response.message || (targetPage > 1 ? "换一批失败" : "搜索失败"));
        }
      }
    } catch (error) {
      // 忽略被取消的请求错误
      if (error instanceof Error) {
        if (error.name === 'AbortError') {
          // 请求被取消是正常行为，不需要显示错误消息
          console.log("请求被取消");
          return; // 直接返回，不显示错误
        }
        console.error("搜索失败:", error);
        toast.error("搜索失败，请稍后重试");
      }
    } finally {
      if (!controller.signal.aborted) {
        setLoading(false);
        setPaging(false);
      }
      // 请求完成后清理引用
      if (abortControllerRef.current === controller) {
        abortControllerRef.current = null;
      }
    }
  }, [keyword, budgetParam, userKey, syncQueryIdToUrl]);

  useEffect(() => {
    if (authLoading) {
      return;
    }
    if (!keyword) {
      setLoading(false);
      return;
    }

    const userChanged = prevUserKeyRef.current !== null && prevUserKeyRef.current !== userKey;
    prevUserKeyRef.current = userKey;
    // 换账号时不能沿用上一个用户的 queryId，否则搜索会话归属校验会失败。
    const effectiveQueryIdParam = userChanged ? "" : queryIdParam;
    const key = `${userKey}|${keyword}|${budgetParam}`;
    if (loadedKeyRef.current === key) {
      return;
    }
    loadedKeyRef.current = key;

    // 返回搜索结果页时优先恢复缓存，避免重复调用搜索接口和重复写入搜索历史。
    const cached = readSearchCache(userKey, keyword, budgetParam);
    if (cached && (!effectiveQueryIdParam || cached.queryId === effectiveQueryIdParam)) {
      restoreSearchCache(cached);
      if (!effectiveQueryIdParam) {
        syncQueryIdToUrl(cached.queryId);
      }
      return;
    }

    // 关键词或预算变化视为新搜索：丢弃旧会话，从第一页重新开始。
    queryIdRef.current = effectiveQueryIdParam;
    void performSearch(1);

    // 清理函数，在组件卸载或依赖项变化时取消任何待处理的请求
    return () => {
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, [authLoading, performSearch, keyword, budgetParam, queryIdParam, userKey, restoreSearchCache, syncQueryIdToUrl]);

  // 游客点分析 → 登录 → 回到这里重放搜索；命中商品后直接进入分析页
  useEffect(() => {
    if (!user || !analyzeProductId || loading || !queryId || products.length === 0) {
      return;
    }
    if (analyzeHandledRef.current === analyzeProductId) {
      return;
    }
    analyzeHandledRef.current = analyzeProductId;
    const target = products.find((item) => String(item.productId) === analyzeProductId);
    if (!target || !target.productId) {
      toast.error("该商品已不在当前结果中，请重新选择");
      return;
    }
    router.push(
      `/analyze?productId=${target.productId}&queryId=${encodeURIComponent(queryId)}${budgetParam ? `&budget=${encodeURIComponent(budgetParam)}` : ''}`
    );
  }, [user, analyzeProductId, loading, queryId, products, budgetParam, router]);

  useEffect(() => {
    void loadFavoriteIds();
  }, [loadFavoriteIds]);

  const handleAnalyze = (product: Product) => {
    if (!user) {
      const back = new URLSearchParams({ keyword, analyze: String(product.productId) });
      if (budgetParam) back.set("budget", budgetParam);
      toast.error("请先登录");
      router.push(`/login?redirect=${encodeURIComponent(`/search?${back.toString()}`)}`);
      return;
    }
    if (!queryId) {
      toast.error("缺少搜索上下文，请重新搜索");
      return;
    }
    if (!product.productId) {
      toast.error("商品缺少有效ID，暂时无法分析");
      return;
    }

    router.push(
      `/analyze?productId=${product.productId}&queryId=${encodeURIComponent(queryId)}${budgetParam ? `&budget=${encodeURIComponent(budgetParam)}` : ''}`
    );
  };

  const handleAddFavorite = async (product: Product) => {
    if (!user) {
      toast.error("请先登录");
      router.push("/login");
      return;
    }

    try {
      const response = await addFavorite({ productId: product.productId });

      if (response.code === RESULT_CODE.SUCCESS) {
        setFavoriteIds((current) => current.includes(product.productId) ? current : [...current, product.productId]);
        toast.success("已添加到收藏");
      } else if (response.message?.includes("已在收藏夹")) {
        setFavoriteIds((current) => current.includes(product.productId) ? current : [...current, product.productId]);
        toast.info("这个商品已经收藏过了");
      } else {
        toast.error(response.message || "添加收藏失败");
      }
    } catch (error) {
      console.error("添加收藏失败:", error);
      toast.error("添加收藏失败，请稍后重试");
    }
  };

  const getMinPrice = (platforms: PlatformPrice[]) => {
    const prices = platforms.map(p => p.price).filter((price) => Number.isFinite(price));
    return prices.length > 0 ? Math.min(...prices) : 0;
  };

  const getMaxPrice = (platforms: PlatformPrice[]) => {
    const prices = platforms.map((p) => p.price).filter((price) => Number.isFinite(price));
    return prices.length > 0 ? Math.max(...prices) : 0;
  };

  return (
    <MainLayout>
      <div className="container mx-auto px-4 py-8">
        <div className="mb-8 text-center">
          <h1 className="text-3xl font-bold text-gray-900 mb-2">搜索结果</h1>
          <p className="text-gray-600">
            找到包含 "<span className="text-[#1677ff] font-medium">{keyword}</span>" 的商品
            {budgetParam && <span>，预算不超过 <span className="text-[#1677ff] font-medium">¥{budgetParam}</span></span>}
          </p>
        </div>

        {loading ? (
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
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
            {products.length > 0 ? (
              products.map((product, index) => {
                const favorited = favoriteIds.includes(product.productId);
                return (
                  <Card key={index} className="overflow-visible group hover:shadow-lg transition-shadow">
                    <div className="relative rounded-t-xl">
                      <HoverPreview preview={<img src={product.img || "/default-product.png"} alt={product.name} className="max-h-[280px] w-[280px] rounded-lg object-contain bg-slate-50 p-3" />} className="block">
                        <img
                          src={product.img || "/default-product.png"}
                          alt={product.name}
                          className="h-48 w-full rounded-t-xl bg-gray-50 p-4 object-contain"
                          onError={(e) => {
                            const target = e.target as HTMLImageElement;
                            target.src = "/default-product.png";
                          }}
                        />
                      </HoverPreview>
                      {product.tag && (
                        <Badge className="absolute top-3 left-3 transform -rotate-12 bg-red-500 hover:bg-red-600">
                          {product.tag}
                        </Badge>
                      )}
                      {favorited && (
                        <Badge className="absolute right-3 top-3 border-rose-200 bg-rose-50 text-rose-600 hover:bg-rose-50">
                          <Star className="mr-1 h-3 w-3 fill-rose-500 text-rose-500" />
                          已收藏
                        </Badge>
                      )}
                    </div>
                    <CardContent className="p-4">
                      <HoverPreview preview={product.name} className="mb-2">
                        <h3 className="font-semibold text-gray-900 line-clamp-2">{product.name}</h3>
                      </HoverPreview>
                      
                      <div className="flex items-center mb-3">
                        <span className="text-lg font-bold text-red-500">¥{getMinPrice(product.platforms)}</span>
                        {getMinPrice(product.platforms) !== getMaxPrice(product.platforms) && (
                          <span className="mx-1 text-gray-500">-</span>
                        )}
                        {getMinPrice(product.platforms) !== getMaxPrice(product.platforms) && (
                          <span className="text-gray-500 line-through">¥{getMaxPrice(product.platforms)}</span>
                        )}
                      </div>

                      <div className="space-y-2 mb-4">
                        {product.platforms.slice(0, 3).map((platform, idx) => (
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
                        {product.platforms.length > 3 && (
                          <HoverPreview
                            preview={product.platforms.map((platform) => `${platform.platform} · ${platform.shopName} · ¥${platform.price}`).join('；')}
                            className="text-center text-sm text-gray-500"
                          >
                            <span>等 {product.platforms.length} 个平台</span>
                          </HoverPreview>
                        )}
                      </div>

                      <div className="flex gap-2">
                        <Button 
                          className="flex-1" 
                          variant="outline" 
                          onClick={() => handleAnalyze(product)}
                        >
                          <Search className="w-4 h-4 mr-1" />
                          深度分析
                        </Button>
                        <Button 
                          variant={favorited ? "secondary" : "outline"}
                          size="icon"
                          disabled={favorited}
                          aria-label={favorited ? "已收藏" : "收藏商品"}
                          title={favorited ? "已收藏" : "收藏商品"}
                          onClick={() => handleAddFavorite(product)}
                        >
                          <Star className={favorited ? "w-4 h-4 fill-rose-500 text-rose-500" : "w-4 h-4"} />
                        </Button>
                      </div>
                    </CardContent>
                  </Card>
                );
              })
            ) : (
              <div className="col-span-full text-center py-12">
                <div className="mx-auto w-24 h-24 bg-gray-100 rounded-full flex items-center justify-center mb-4">
                  <Search className="w-12 h-12 text-gray-400" />
                </div>
                <h3 className="text-xl font-medium text-gray-900 mb-2">未找到相关商品</h3>
                <p className="text-gray-600 mb-6">没有找到与 "{keyword}" 相关的商品，请尝试其他关键词</p>
                <Button onClick={() => router.back()}>返回上一页</Button>
              </div>
            )}
          </div>
        )}

        {!loading && products.length > 0 && (
          <div className="mt-8 flex flex-col items-center gap-2">
            <Button
              variant="outline"
              className="gap-2"
              onClick={() => void performSearch(pageNum + 1)}
              disabled={paging || !hasMore}
            >
              <RefreshCw className={paging ? "h-4 w-4 animate-spin" : "h-4 w-4"} />
              {paging ? "加载中..." : "换一批"}
            </Button>
            <p className="text-sm text-gray-500">
              {hasMore
                ? `已展示 ${(pageNum - 1) * pageSize + 1}-${(pageNum - 1) * pageSize + products.length} 个，共 ${total} 个`
                : `共 ${total} 个商品，已全部展示`}
            </p>
          </div>
        )}
      </div>
    </MainLayout>
  );
}

// 主页面组件，用 Suspense 包裹
export default function SearchPage() {
  return (
    <Suspense fallback={
      <MainLayout>
        <div className="container mx-auto px-4 py-8">
          <div className="mb-8 text-center">
            <h1 className="text-3xl font-bold text-gray-900 mb-2">搜索结果</h1>
            <p className="text-gray-600">正在加载...</p>
          </div>
        </div>
      </MainLayout>
    }>
      <SearchPageContent />
    </Suspense>
  );
}

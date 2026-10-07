'use client';

import { Suspense, useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { ArrowLeft, Heart, Loader2, Search, Sparkles } from 'lucide-react';
import { useRouter, useSearchParams } from 'next/navigation';
import { MainLayout } from '@/components/layout/MainLayout';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Input } from '@/components/ui/input';
import { searchProducts, addFavorite, getFavoriteList } from '@/lib/api';
import { Product } from '@/types/api';
import { useAuth } from '@/contexts/AuthContext';
import { toast } from 'sonner';
import { RESULT_CODE } from '@/config/api';

const CATEGORY_NAMES: Record<string, string> = {
  phone: '手机数码',
  beauty: '美妆护肤',
  appliance: '家用电器',
  digital: '电脑办公',
  food: '食品生鲜',
  fashion: '服饰鞋包',
  home: '家居家装',
  sports: '运动户外',
};

function minPrice(product: Product) {
  const values = (product.platforms || [])
    .map((platform) => platform.price)
    .filter((price) => Number.isFinite(price));
  return values.length ? Math.min(...values) : null;
}

function CategoryContent() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { user } = useAuth();
  const categoryId = searchParams.get('id') || '';
  const categoryName = searchParams.get('name') || CATEGORY_NAMES[categoryId] || categoryId;
  const [keyword, setKeyword] = useState(categoryName);
  const [products, setProducts] = useState<Product[]>([]);
  const [queryId, setQueryId] = useState('');
  const [loading, setLoading] = useState(true);
  const [searching, setSearching] = useState(false);
  const [favoriteIds, setFavoriteIds] = useState<number[]>([]);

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
      // 收藏状态标记加载失败不影响分类商品展示。
    }
  }, [user]);

  const loadProducts = useCallback(async (value: string) => {
    const normalized = value.trim();
    if (!normalized) return;
    setSearching(true);
    try {
      const response = await searchProducts({
        keyword: normalized,
        pageNum: 1,
        pageSize: 10,
      });
      if (response.code === RESULT_CODE.SUCCESS) {
        setProducts(response.data?.list || []);
        setQueryId(response.data?.queryId || '');
      } else {
        toast.error(response.message || '分类商品加载失败');
      }
    } catch (error) {
      toast.error(error instanceof Error ? error.message : '分类商品加载失败，请稍后重试');
    } finally {
      setLoading(false);
      setSearching(false);
    }
  }, [user?.userId]);

  useEffect(() => {
    void loadProducts(categoryName);
  }, [categoryName, loadProducts]);

  useEffect(() => {
    void loadFavoriteIds();
  }, [loadFavoriteIds]);

  const handleSearch = (event: React.FormEvent) => {
    event.preventDefault();
    void loadProducts(keyword);
  };

  const handleFavorite = async (product: Product) => {
    if (!user) {
      toast.error('请先登录');
      router.push('/login');
      return;
    }
    try {
      const response = await addFavorite({ productId: product.productId });
      if (response.code === RESULT_CODE.SUCCESS) {
        setFavoriteIds((current) => current.includes(product.productId) ? current : [...current, product.productId]);
        toast.success('已添加到收藏');
      } else if (response.message?.includes('已在收藏夹')) {
        setFavoriteIds((current) => current.includes(product.productId) ? current : [...current, product.productId]);
        toast.info('这个商品已经收藏过了');
      } else {
        toast.error(response.message || '收藏失败');
      }
    } catch (error) {
      toast.error(error instanceof Error ? error.message : '收藏失败，请稍后重试');
    }
  };

  return (
    <MainLayout>
      <div className="min-h-screen bg-slate-50">
        <div className="mx-auto max-w-7xl px-4 py-8">
          <div className="mb-6 flex flex-wrap items-center gap-3">
            <Link href="/" className="inline-flex items-center gap-2 text-sm text-slate-600 hover:text-blue-600">
              <ArrowLeft className="h-4 w-4" />返回首页
            </Link>
            <Badge variant="outline">{categoryName || '商品分类'}</Badge>
            <span className="text-sm text-slate-500">{loading ? '正在加载' : `共 ${products.length} 件商品`}</span>
          </div>

          <form onSubmit={handleSearch} className="mb-8 flex gap-2">
            <div className="relative flex-1">
              <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <Input
                value={keyword}
                onChange={(event) => setKeyword(event.target.value)}
                placeholder={`搜索${categoryName || '商品'}...`}
                className="h-11 bg-white pl-10"
              />
            </div>
            <Button type="submit" disabled={searching || !keyword.trim()}>
              {searching ? <Loader2 className="animate-spin" /> : <Search />}搜索
            </Button>
          </form>

          {loading ? (
            <div className="flex min-h-64 items-center justify-center text-sm text-slate-500">
              <Loader2 className="mr-2 h-5 w-5 animate-spin" />正在从后端加载商品
            </div>
          ) : products.length === 0 ? (
            <div className="rounded-lg border border-dashed border-slate-300 bg-white py-16 text-center">
              <Search className="mx-auto mb-3 h-10 w-10 text-slate-300" />
              <h2 className="text-lg font-semibold text-slate-900">暂时没有找到商品</h2>
              <p className="mt-1 text-sm text-slate-500">换个关键词，或者回到首页重新搜索。</p>
            </div>
          ) : (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
              {products.map((product) => {
                const price = minPrice(product);
                const favorited = favoriteIds.includes(product.productId);
                return (
                  <Card key={product.productId} className="overflow-hidden border-slate-200 bg-white">
                    <div className="relative flex h-48 items-center justify-center bg-slate-100">
                      <img
                        src={product.img || '/default-product.png'}
                        alt={product.name}
                        className="h-full w-full object-contain p-4"
                        onError={(event) => { event.currentTarget.src = '/default-product.png'; }}
                      />
                      {favorited && (
                        <Badge className="absolute left-3 top-3 border-rose-200 bg-rose-50 text-rose-600 hover:bg-rose-50">
                          <Heart className="mr-1 h-3 w-3 fill-rose-500 text-rose-500" />
                          已收藏
                        </Badge>
                      )}
                      <button
                        type="button"
                        disabled={favorited}
                        onClick={() => void handleFavorite(product)}
                        className="absolute right-3 top-3 rounded-full bg-white/90 p-2 text-slate-500 shadow-sm hover:text-rose-500 disabled:cursor-default disabled:text-rose-500"
                        aria-label={favorited ? '已收藏' : '收藏商品'}
                        title={favorited ? '已收藏' : '收藏商品'}
                      >
                        <Heart className={favorited ? 'h-4 w-4 fill-rose-500 text-rose-500' : 'h-4 w-4'} />
                      </button>
                    </div>
                    <CardContent className="space-y-3 p-4">
                      <div className="flex items-start justify-between gap-2">
                        <h3 className="line-clamp-2 text-sm font-semibold leading-5 text-slate-900">{product.name}</h3>
                        {product.tag && <Badge variant="secondary" className="shrink-0 text-[10px]">{product.tag}</Badge>}
                      </div>
                      <div className="flex items-baseline justify-between">
                        <span className="text-xs text-slate-500">全网最低</span>
                        <span className="text-lg font-bold text-rose-600">{price === null ? '暂无报价' : `¥${price.toFixed(2)}`}</span>
                      </div>
                      <div className="space-y-1 text-xs text-slate-500">
                        {(product.platforms || []).slice(0, 3).map((platform) => (
                          <div key={`${platform.platform}-${platform.shopName}`} className="flex justify-between gap-2">
                            <span className="truncate">{platform.platform} · {platform.shopName}</span>
                            <span className="shrink-0 text-slate-700">¥{platform.price.toFixed(2)}</span>
                          </div>
                        ))}
                      </div>
                      <Button
                        className="w-full"
                        variant="outline"
                        disabled={!queryId}
                        onClick={() => router.push(`/analyze?productId=${product.productId}&queryId=${encodeURIComponent(queryId)}`)}
                      >
                        <Sparkles />深度分析
                      </Button>
                    </CardContent>
                  </Card>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </MainLayout>
  );
}

function CategoryLoading() {
  return (
    <MainLayout>
      <div className="flex min-h-[60vh] items-center justify-center text-sm text-slate-500">
        <Loader2 className="mr-2 h-5 w-5 animate-spin" />加载中...
      </div>
    </MainLayout>
  );
}

export default function CategoryPage() {
  return (
    <Suspense fallback={<CategoryLoading />}>
      <CategoryContent />
    </Suspense>
  );
}

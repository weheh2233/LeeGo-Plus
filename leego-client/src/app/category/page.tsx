'use client';

import React, { Suspense, useState, useEffect, useCallback } from 'react';
import { useSearchParams, useRouter } from 'next/navigation';
import Link from 'next/link';
import Image from 'next/image';
import { Input } from '@/components/ui/input';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Skeleton } from '@/components/ui/skeleton';
import { Search, Heart, TrendingUp, Star, Sparkles, ArrowLeft, Loader2, Grid, List } from 'lucide-react';
import { cn, getPlatformColor, getPlatformName, formatPrice } from '@/lib/utils';
import { toast } from 'sonner';
import { format } from 'date-fns';

interface Product {
  id: string;
  title: string;
  image: string;
  prices: Array<{
    platform: string;
    price: number;
    link: string;
  }>;
  rating?: number;
  sales?: number;
  platforms: string[];
}

// 分类Mock数据
const CATEGORY_DATA: Record<string, {
  name: string;
  products: Product[];
}> = {
  phone: {
    name: '手机数码',
    products: [
      {
        id: 'phone_001',
        title: 'iPhone 15 Pro Max 256GB 钛金色 苹果官方正品 全网通5G',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 8999, link: 'https://jd.com' },
          { platform: 'taobao', price: 8799, link: 'https://taobao.com' },
          { platform: 'pdd', price: 8599, link: 'https://pdd.com' },
          { platform: 'suning', price: 8899, link: 'https://suning.com' }
        ],
        rating: 4.9,
        sales: 256000,
        platforms: ['jd', 'taobao', 'pdd', 'suning']
      },
      {
        id: 'phone_002',
        title: '小米14 Pro 16GB+512GB 骁龙8Gen3 徕卡影像',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 4999, link: 'https://jd.com' },
          { platform: 'taobao', price: 4799, link: 'https://taobao.com' },
          { platform: 'pdd', price: 4699, link: 'https://pdd.com' }
        ],
        rating: 4.8,
        sales: 156000,
        platforms: ['jd', 'taobao', 'pdd']
      },
      {
        id: 'phone_003',
        title: '华为Mate60 Pro 12GB+512GB 卫星通话 麒麟芯片',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 6999, link: 'https://jd.com' },
          { platform: 'taobao', price: 6799, link: 'https://taobao.com' },
          { platform: 'suning', price: 6899, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 420000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'phone_004',
        title: 'OPPO Find X7 Ultra 16GB+512GB 哈苏影像',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 5999, link: 'https://jd.com' },
          { platform: 'taobao', price: 5799, link: 'https://taobao.com' },
          { platform: 'pdd', price: 5599, link: 'https://pdd.com' }
        ],
        rating: 4.7,
        sales: 89000,
        platforms: ['jd', 'taobao', 'pdd']
      },
      {
        id: 'phone_005',
        title: 'vivo X100 Pro 16GB+512GB 蔡司光学镜头',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 5499, link: 'https://jd.com' },
          { platform: 'taobao', price: 5299, link: 'https://taobao.com' },
          { platform: 'suning', price: 5399, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 67000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'phone_006',
        title: '三星Galaxy S24 Ultra 12GB+512GB AI影像',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 9699, link: 'https://jd.com' },
          { platform: 'taobao', price: 9499, link: 'https://taobao.com' },
          { platform: 'amazon', price: 9299, link: 'https://amazon.com' }
        ],
        rating: 4.7,
        sales: 45000,
        platforms: ['jd', 'taobao', 'amazon']
      }
    ]
  },
  beauty: {
    name: '美妆护肤',
    products: [
      {
        id: 'beauty_001',
        title: '雅诗兰黛小棕瓶精华液50ml 修护肌肤 淡化细纹',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 899, link: 'https://jd.com' },
          { platform: 'taobao', price: 859, link: 'https://taobao.com' },
          { platform: 'suning', price: 879, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 185000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'beauty_002',
        title: '兰蔻小黑瓶精华肌底液50ml 维稳修护',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 1080, link: 'https://jd.com' },
          { platform: 'taobao', price: 1050, link: 'https://taobao.com' },
          { platform: 'tmall', price: 1030, link: 'https://tmall.com' }
        ],
        rating: 4.9,
        sales: 156000,
        platforms: ['jd', 'taobao', 'tmall']
      },
      {
        id: 'beauty_003',
        title: 'SK-II神仙水230ml 护肤精华露 改善肌肤',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 1699, link: 'https://jd.com' },
          { platform: 'taobao', price: 1599, link: 'https://taobao.com' },
          { platform: 'suning', price: 1649, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 234000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'beauty_004',
        title: '海蓝之谜精华面霜60ml 修护保湿 舒缓肌肤',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 2180, link: 'https://jd.com' },
          { platform: 'taobao', price: 2080, link: 'https://taobao.com' },
          { platform: 'suning', price: 2130, link: 'https://suning.com' }
        ],
        rating: 4.9,
        sales: 89000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  },
  appliance: {
    name: '家用电器',
    products: [
      {
        id: 'appliance_001',
        title: '戴森吹风机HD15 新一代 Supersonic 电吹风',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 2699, link: 'https://jd.com' },
          { platform: 'taobao', price: 2499, link: 'https://taobao.com' },
          { platform: 'tmall', price: 2599, link: 'https://tmall.com' }
        ],
        rating: 4.9,
        sales: 128000,
        platforms: ['jd', 'taobao', 'tmall']
      },
      {
        id: 'appliance_002',
        title: '石头扫地机器人G20 扫拖一体 智能规划',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 4999, link: 'https://jd.com' },
          { platform: 'taobao', price: 4799, link: 'https://taobao.com' },
          { platform: 'suning', price: 4899, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 67000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'appliance_003',
        title: '添可洗地机3.0 LED 智能拖吸尘一体',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 3499, link: 'https://jd.com' },
          { platform: 'taobao', price: 3299, link: 'https://taobao.com' },
          { platform: 'pdd', price: 3199, link: 'https://pdd.com' }
        ],
        rating: 4.7,
        sales: 89000,
        platforms: ['jd', 'taobao', 'pdd']
      }
    ]
  },
  digital: {
    name: '电脑办公',
    products: [
      {
        id: 'digital_001',
        title: '联想拯救者Y9000P 2024款 i9-14900HX RTX4060',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 10999, link: 'https://jd.com' },
          { platform: 'taobao', price: 10499, link: 'https://taobao.com' },
          { platform: 'suning', price: 10799, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 45000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'digital_002',
        title: '索尼WH-1000XM5 头戴式无线蓝牙降噪耳机',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 2299, link: 'https://jd.com' },
          { platform: 'taobao', price: 2199, link: 'https://taobao.com' },
          { platform: 'amazon', price: 2099, link: 'https://amazon.com' }
        ],
        rating: 4.9,
        sales: 156000,
        platforms: ['jd', 'taobao', 'amazon']
      },
      {
        id: 'digital_003',
        title: 'Apple MacBook Pro 14寸 M3 Pro芯片 18+512GB',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 16999, link: 'https://jd.com' },
          { platform: 'taobao', price: 16499, link: 'https://taobao.com' },
          { platform: 'suning', price: 16799, link: 'https://suning.com' }
        ],
        rating: 4.9,
        sales: 78000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  },
  food: {
    name: '食品生鲜',
    products: [
      {
        id: 'food_001',
        title: '三只松鼠坚果礼盒 每日坚果混合装 1.52kg',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 89, link: 'https://jd.com' },
          { platform: 'taobao', price: 79, link: 'https://taobao.com' },
          { platform: 'pdd', price: 69, link: 'https://pdd.com' }
        ],
        rating: 4.7,
        sales: 890000,
        platforms: ['jd', 'taobao', 'pdd']
      },
      {
        id: 'food_002',
        title: '阳澄湖大闸蟹礼券 4两公蟹3两母蟹 8只装',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 599, link: 'https://jd.com' },
          { platform: 'taobao', price: 559, link: 'https://taobao.com' },
          { platform: 'suning', price: 579, link: 'https://suning.com' }
        ],
        rating: 4.8,
        sales: 234000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  },
  fashion: {
    name: '服饰鞋包',
    products: [
      {
        id: 'fashion_001',
        title: '耐克Air Jordan 1 Retro High OG 篮球鞋',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 1499, link: 'https://jd.com' },
          { platform: 'taobao', price: 1399, link: 'https://taobao.com' },
          { platform: 'pdd', price: 1299, link: 'https://pdd.com' }
        ],
        rating: 4.8,
        sales: 156000,
        platforms: ['jd', 'taobao', 'pdd']
      },
      {
        id: 'fashion_002',
        title: 'LV Neverfull 中号老花购物袋 单肩包',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 14400, link: 'https://jd.com' },
          { platform: 'taobao', price: 13800, link: 'https://taobao.com' },
          { platform: 'suning', price: 14100, link: 'https://suning.com' }
        ],
        rating: 4.9,
        sales: 45000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  },
  home: {
    name: '家居家装',
    products: [
      {
        id: 'home_001',
        title: '芝华仕头等舱电动沙发 头层牛皮 客厅真皮沙发',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 8999, link: 'https://jd.com' },
          { platform: 'taobao', price: 8499, link: 'https://taobao.com' },
          { platform: 'suning', price: 8799, link: 'https://suning.com' }
        ],
        rating: 4.7,
        sales: 34000,
        platforms: ['jd', 'taobao', 'suning']
      },
      {
        id: 'home_002',
        title: '宜家汉尼斯沙发床 两用可折叠 书房客房',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 2999, link: 'https://jd.com' },
          { platform: 'taobao', price: 2799, link: 'https://taobao.com' },
          { platform: 'suning', price: 2899, link: 'https://suning.com' }
        ],
        rating: 4.6,
        sales: 23000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  },
  sports: {
    name: '运动户外',
    products: [
      {
        id: 'sports_001',
        title: 'Nike耐克Air Zoom Pegasus飞马40跑步鞋',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 899, link: 'https://jd.com' },
          { platform: 'taobao', price: 799, link: 'https://taobao.com' },
          { platform: 'pdd', price: 699, link: 'https://pdd.com' }
        ],
        rating: 4.8,
        sales: 89000,
        platforms: ['jd', 'taobao', 'pdd']
      },
      {
        id: 'sports_002',
        title: '迪卡侬折叠自行车 城市通勤款 24速',
        image: '/placeholder.svg',
        prices: [
          { platform: 'jd', price: 1299, link: 'https://jd.com' },
          { platform: 'taobao', price: 1199, link: 'https://taobao.com' },
          { platform: 'suning', price: 1249, link: 'https://suning.com' }
        ],
        rating: 4.7,
        sales: 56000,
        platforms: ['jd', 'taobao', 'suning']
      }
    ]
  }
};

function CategoryContent() {
  const searchParams = useSearchParams();
  const router = useRouter();
  const categoryId = searchParams.get('id') || '';
  const categoryName = searchParams.get('name') || '';
  
  const [category, setCategory] = useState<{ name: string; products: Product[] } | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [favorites, setFavorites] = useState<string[]>([]);
  const [searchKeyword, setSearchKeyword] = useState('');

  useEffect(() => {
    loadCategory();
  }, [categoryId]);

  const loadCategory = async () => {
    setIsLoading(true);
    // 模拟加载延迟
    await new Promise(resolve => setTimeout(resolve, 300));
    
    const data = CATEGORY_DATA[categoryId];
    if (data) {
      setCategory(data);
    } else {
      setCategory(null);
    }
    setIsLoading(false);
  };

  // eslint-disable-next-line react-hooks/exhaustive-deps
  const toggleFavorite = useCallback((productId: string) => {
    setFavorites(prev => {
      if (prev.includes(productId)) {
        toast.success('已取消收藏');
        return prev.filter(id => id !== productId);
      } else {
        toast.success('已添加到收藏');
        return [...prev, productId];
      }
    });
  }, []);

  // 模糊搜索商品
  const filteredProducts = useCallback(() => {
    if (!category?.products) return [];
    if (!searchKeyword.trim()) {
      return category.products;
    }
    const keyword = searchKeyword.toLowerCase().trim();
    return category.products.filter(product => {
      const title = product.title.toLowerCase();
      // 完全匹配
      if (title.includes(keyword)) return true;
      // 逐字匹配（模糊搜索）
      const chars = keyword.split('');
      return chars.every(char => title.includes(char));
    });
  }, [category?.products, searchKeyword]);

  // 获取当前显示的商品
  const displayProducts = filteredProducts();

  if (isLoading) {
    return (
      <div className="min-h-screen bg-gradient-to-br from-slate-50 to-blue-50">
        <div className="max-w-7xl mx-auto px-4 py-8">
          <Skeleton className="h-10 w-48 mb-6" />
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
            {Array.from({ length: 8 }).map((_, i) => (
              <Card key={i} className="overflow-hidden">
                <Skeleton className="h-48" />
                <CardContent className="p-4">
                  <Skeleton className="h-4 w-3/4 mb-2" />
                  <Skeleton className="h-6 w-1/3" />
                </CardContent>
              </Card>
            ))}
          </div>
        </div>
      </div>
    );
  }

  if (!category) {
    return (
      <div className="min-h-screen bg-gradient-to-br from-slate-50 to-blue-50 flex items-center justify-center">
        <div className="text-center">
          <div className="inline-flex items-center justify-center w-20 h-20 rounded-full bg-slate-100 mb-4">
            <Grid className="w-10 h-10 text-slate-400" />
          </div>
          <h3 className="text-lg font-medium text-slate-900 mb-2">未找到该分类</h3>
          <Link href="/">
            <Button className="bg-[#1677ff] hover:bg-[#0958d9]">返回首页</Button>
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gradient-to-br from-slate-50 to-blue-50">
      {/* Header */}
      <div className="sticky top-0 z-50 bg-white/80 backdrop-blur-xl border-b border-slate-200 shadow-sm">
        <div className="max-w-7xl mx-auto px-4 py-4">
          <div className="flex items-center gap-4 mb-4">
            <Link href="/" className="flex items-center gap-2 text-slate-600 hover:text-[#1677ff] transition-colors">
              <ArrowLeft className="w-5 h-5" />
              <span>返回</span>
            </Link>
            <div className="flex items-center gap-2">
              <div className="w-8 h-8 rounded-lg bg-gradient-to-br from-[#1677ff] to-[#0958d9] flex items-center justify-center">
                <Grid className="w-5 h-5 text-white" />
              </div>
              <span className="font-bold text-slate-900 text-lg">{category.name}</span>
            </div>
            <Badge className="bg-slate-100 text-slate-600 ml-auto">
              共{displayProducts.length}件商品
            </Badge>
          </div>

          {/* Search */}
          <div className="relative">
            <Search className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400" />
            <Input
              type="text"
              placeholder={`在${category.name}中搜索...`}
              value={searchKeyword}
              onChange={(e) => setSearchKeyword(e.target.value)}
              className="h-11 pl-12 pr-4 bg-slate-50 border-slate-200 focus:border-[#1677ff] focus:ring-[#1677ff]/20"
            />
          </div>
        </div>
      </div>

      {/* Products Grid */}
      <div className="max-w-7xl mx-auto px-4 py-6">
        {displayProducts.length > 0 ? (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
            {displayProducts.map((product) => {
              const minPrice = Math.min(...product.prices.map((p) => p.price));
              const maxPrice = Math.max(...product.prices.map((p) => p.price));

              return (
                <Card
                  key={product.id}
                  className="group overflow-hidden hover:shadow-xl transition-all duration-300 hover:-translate-y-1"
                >
                  <div className="relative h-48 bg-slate-100 overflow-hidden">
                    <Image
                      src={product.image || '/default-product.png'}
                      alt={product.title}
                      fill
                      className="object-cover group-hover:scale-105 transition-transform duration-300 pointer-events-none"
                    />
                    <button
                      onClick={() => toggleFavorite(product.id)}
                      className={cn(
                        'absolute top-3 right-3 w-9 h-9 rounded-full flex items-center justify-center transition-all shadow-lg z-20',
                        favorites.includes(product.id)
                          ? 'bg-red-500 text-white'
                          : 'bg-white/90 text-slate-400 hover:text-red-500'
                      )}
                    >
                      <Heart className={cn('w-5 h-5', favorites.includes(product.id) && 'fill-current')} />
                    </button>
                    <div className="absolute bottom-3 left-3">
                      <Badge className="bg-slate-900/70 backdrop-blur text-white text-xs px-2 py-1">
                        {product.prices.length}个平台比价
                      </Badge>
                    </div>
                  </div>

                  <CardContent className="p-4 [&>div]:overflow-visible">
                    <Link href={`/analyze?productData=${encodeURIComponent(JSON.stringify(product))}`}>
                      <h3 className="font-medium text-slate-900 line-clamp-2 mb-2 hover:text-[#1677ff] transition-colors cursor-pointer">
                        {product.title}
                      </h3>
                    </Link>

                    {/* Price Comparison */}
                    <div className="bg-gradient-to-r from-slate-50 to-blue-50 rounded-lg p-3 mb-3">
                      <div className="flex items-center justify-between mb-2">
                        <span className="text-xs font-medium text-slate-500">全网比价</span>
                        {maxPrice > minPrice && (
                          <span className="text-xs text-[#1677ff]">差价¥{maxPrice - minPrice}</span>
                        )}
                      </div>
                      <div className="space-y-1">
                        {product.prices.slice(0, 3).map((p, idx) => (
                          <div
                            key={idx}
                            className="flex items-center justify-between p-1.5 rounded text-xs"
                          >
                            <div className="flex items-center gap-1.5">
                              <span
                                className="w-2 h-2 rounded-full"
                                style={{ backgroundColor: getPlatformColor(p.platform) }}
                              />
                              <span className="text-slate-600">{getPlatformName(p.platform)}</span>
                            </div>
                            <div className="flex items-center gap-2">
                              <span className={cn(
                                'font-semibold',
                                p.price === minPrice ? 'text-emerald-600' : 'text-slate-700'
                              )}>
                                ¥{p.price}
                              </span>
                              <Button
                                size="sm"
                                variant={p.price === minPrice ? "default" : "outline"}
                                onClick={() => window.open(p.link, '_blank')}
                                className={cn(
                                  'h-5 px-1.5 text-xs relative z-20',
                                  p.price === minPrice
                                    ? 'bg-emerald-500 hover:bg-emerald-600 text-white'
                                    : 'border-[#1677ff] text-[#1677ff] hover:bg-[#1677ff] hover:text-white'
                                )}
                              >
                                购买
                              </Button>
                            </div>
                          </div>
                        ))}
                      </div>
                    </div>

                    {/* Rating & Sales */}
                    {(product.rating || product.sales) && (
                      <div className="flex items-center gap-3 text-sm text-slate-500 mb-3">
                        {product.rating && (
                          <span className="flex items-center gap-1">
                            <Star className="w-4 h-4 text-amber-400 fill-current" />
                            {product.rating}
                          </span>
                        )}
                        {product.sales && (
                          <span className="flex items-center gap-1">
                            <TrendingUp className="w-4 h-4 text-emerald-500" />
                            {product.sales >= 1000 ? `${(product.sales / 1000).toFixed(0)}k` : product.sales}
                          </span>
                        )}
                      </div>
                    )}

                    {/* Bottom Actions */}
                    <div className="flex items-center justify-between">
                      <div>
                        <span className="text-xs text-slate-400">全网最低</span>
                        <p className="text-lg font-bold text-emerald-600">
                          ¥{formatPrice(minPrice)}
                        </p>
                      </div>
                      <Link href={`/analyze?productData=${encodeURIComponent(JSON.stringify(product))}`}>
                        <Button size="sm" variant="outline" className="border-purple-500 text-purple-600 hover:bg-purple-50">
                          <Sparkles className="w-4 h-4 mr-1" />
                          AI分析
                        </Button>
                      </Link>
                    </div>
                  </CardContent>
                </Card>
              );
            })}
          </div>
        ) : (
          <div className="text-center py-20">
            <div className="inline-flex items-center justify-center w-20 h-20 rounded-full bg-slate-100 mb-4">
              <Search className="w-10 h-10 text-slate-400" />
            </div>
            <h3 className="text-lg font-medium text-slate-900 mb-2">未找到相关商品</h3>
            <p className="text-slate-500">换个关键词试试</p>
          </div>
        )}
      </div>
    </div>
  );
}

function CategoryLoading() {
  return (
    <div className="min-h-screen bg-gradient-to-br from-slate-50 to-blue-50 flex items-center justify-center">
      <div className="text-center">
        <Loader2 className="w-12 h-12 text-[#1677ff] animate-spin mx-auto mb-4" />
        <p className="text-slate-500">加载中...</p>
      </div>
    </div>
  );
}

export default function CategoryPage() {
  return (
    <Suspense fallback={<CategoryLoading />}>
      <CategoryContent />
    </Suspense>
  );
}

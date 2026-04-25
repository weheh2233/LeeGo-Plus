"use client";
import React, { useState } from "react";
import { useRouter } from "next/navigation";
import { MainLayout } from "@/components/layout/MainLayout";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { toast } from "sonner";

import {
    Search,
    ShoppingBag,
    Sparkles,
    Shield,
    DollarSign,
    TrendingUp,
    Camera,
    ArrowRight,
    Zap,
    ChevronRight,
    Upload,
    X,
    DollarSign as Budget,
    CheckCircle2,
} from "lucide-react";

import { cn, getPlatformColor, getPlatformName } from "@/lib/utils";
import { searchProducts } from "@/lib/api";
import { useAuth } from "@/contexts/AuthContext";

interface Product {
    name: string;
    img?: string;
    tag?: string;
    platforms: PlatformPrice[];
}

interface PlatformPrice {
    platform: string;
    shopName: string;
    price: number;
}

const hotSearchKeywords = ["篮球鞋", "跑鞋", "运动服", "户外装备", "健身器材"];
const hotKeywords = ["iPhone 15", "笔记本电脑", "运动鞋", "护肤品套装", "平板电脑", "智能手表"];

const features = [{
    icon: Search,
    title: "全网比价",
    description: "聚合淘宝、天猫、京东、拼多多等平台价格，一键查看全网最低价",
    details: ["实时抓取各大电商平台商品价格", "智能识别同款商品不同店铺", "价格走势图表，历史低价一目了然", "支持价格提醒，设置心仪价位自动通知"],
    color: "from-blue-500 to-cyan-500"
}, {
    icon: Sparkles,
    title: "AI智能分析",
    description: "基于商品历史数据，智能评估商品价值，给代理购值评分",

    details: [
        "理购值评分：0-100分综合评估商品性价比",
        "AI智能推荐：基于用户偏好精准推荐",
        "历史价格分析：判断当前是否为最佳购买时机",
        "同款对比：找出性价比最高的规格版本"
    ],

    color: "from-purple-500 to-pink-500"
}, {
    icon: Shield,
    title: "消费预警",
    description: "识别虚假宣传、假冒伪劣、价格陷阱等消费风险",
    details: ["假货风险提示：高仿、翻新机鉴别", "价格陷阱预警：先涨后降识别", "虚假评价分析：识别刷单和虚假好评", "商家信用评估：基于多维度数据评分"],
    color: "from-emerald-500 to-green-500"
}, {
    icon: DollarSign,
    title: "省钱攻略",
    description: "提供0成本替代方案，教你花最少的钱买最合适的东西",
    details: ["替代方案推荐：同效果更低价产品", "优惠券聚合：全网优惠一网打尽", "最佳购买时机建议：基于历史数据预测", "组合购买攻略：如何买最划算"],
    color: "from-amber-500 to-orange-500"
}];

export default function HomePage() {
    const router = useRouter();
    const [keyword, setKeyword] = useState("");
    const [searchType, setSearchType] = useState<"keyword" | "image" | "budget">("keyword");
    const [isSearchFocused, setIsSearchFocused] = useState(false);
    const [selectedImage, setSelectedImage] = useState<string | null>(null);
    const [imageFile, setImageFile] = useState<File | null>(null);
    const [showSuggestions, setShowSuggestions] = useState(false);
    const [budgetMin, setBudgetMin] = useState<string>("");
    const [budgetMax, setBudgetMax] = useState<string>("");
    const [showBudgetInput, setShowBudgetInput] = useState(false);
    const [budgetAmount, setBudgetAmount] = useState("");

    const handleSearch = (e?: React.FormEvent) => {
        if (e) e.preventDefault();

        if (searchType === "keyword") {
            if (keyword.trim()) {
                router.push(`/search?keyword=${encodeURIComponent(keyword.trim())}`);
                setShowSuggestions(false);
            } else {
                toast.error("请输入搜索关键词");
            }
        } else if (searchType === "image") {
            toast.error("图片搜索功能暂未实现");
        } else if (searchType === "budget") {
            if (keyword.trim()) {
                // 构建查询参数，包含预算信息
                const params = new URLSearchParams({
                    keyword: keyword.trim()
                });
                
                if (budgetAmount) params.append('budget', budgetAmount);
                
                router.push(`/search?${params.toString()}`);
                setShowSuggestions(false);
            } else {
                toast.error("请输入搜索关键词");
            }
        }
    };

    // 移除处理搜索建议点击的函数，因为我们不再显示它们
    // const handleSuggestionClick = (product: Product) => {
    //     router.push(`/analyze?productData=${encodeURIComponent(JSON.stringify([product]))}`);
    //     setShowSuggestions(false);
    // };

    const handleHotKeywordClick = (kw: string) => {
        setKeyword(kw);
        router.push(`/search?keyword=${encodeURIComponent(kw)}`);
        setShowSuggestions(false);
    };

    // 移除获取商品最低价格的函数，因为我们不再显示搜索建议
    // const getMinPrice = (platforms: PlatformPrice[]) => {
    //     return Math.min(...platforms.map(p => p.price));
    // };

    return (
        <MainLayout>
            {}
            <section
                className="relative z-10 bg-gradient-to-br from-[#1677ff] via-[#0958d9] to-[#003eb3]">
                {}
                <div className="absolute inset-0">
                    <div
                        className="absolute top-0 left-0 w-full h-full bg-[url('data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iNDAiIGhlaWdodD0iNDAiIHZpZXdCb3g9IjAgMCA0MCA0MCIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj48ZyBmaWxsPSJub25lIiBmaWxsLXJ1bGU9ImV2ZW5vZGQiPjxwYXRoIGQ9Ik0wIDBoNDB2NDBoLTQweiIvPjxwYXRoIGQ9Ik00MCAyMGgtNDBNMjAgNDB2LTQwIiBzdHJva2U9IiNmZmZmZmYlMjMwMCIgc3Ryb2tlLW9wYWNpdHk9Ii4wNSIvPjwvZz48L3N2Zz4=')] opacity-40" />
                    <div
                        className="absolute top-20 left-10 w-72 h-72 bg-white/10 rounded-full blur-3xl" />
                    <div
                        className="absolute bottom-20 right-10 w-96 h-96 bg-blue-400/20 rounded-full blur-3xl" />
                    <div
                        className="absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 w-[800px] h-[800px] bg-blue-500/10 rounded-full blur-3xl" />
                </div>
                <div className="container mx-auto px-4 py-16 md:py-24 relative z-10">
                    <div className="text-center max-w-4xl mx-auto animate-fade-in">
                        {}
                        <div className="flex items-center justify-center gap-3 mb-6">
                            <div
                                className="w-14 h-14 rounded-2xl bg-white/20 backdrop-blur flex items-center justify-center shadow-lg">
                                <ShoppingBag className="w-8 h-8 text-white" />
                            </div>
                           
                        </div>
                        {}
                        <h2
                            className="text-2xl md:text-3xl lg:text-4xl font-bold text-white mb-4 leading-tight">全网价格对比 · AI深度分析
                                                                                                </h2>
                        <p className="text-lg md:text-xl text-blue-100 mb-10">让每一分钱都花得明明白白
                                                                                                </p>
                        {}
                        <div className="relative z-[100] max-w-3xl mx-auto">
                            <Card
                                className={cn(
                                    "border-0 shadow-2xl transition-all duration-300",
                                    isSearchFocused && "ring-4 ring-white/20"
                                )}>
                                <CardContent className="p-2">
                                    <form onSubmit={handleSearch}>
                                        <div className="flex items-center gap-2">
                                            {}
                                            <Tabs
                                                value={searchType}
                                                onValueChange={v => {
                                                    setSearchType(v as "keyword" | "image" | "budget");
                                                    setShowBudgetInput(v === "budget");
                                                }}
                                                className="w-auto">
                                                    <TabsList className="h-10 bg-slate-100 dark:bg-slate-800 p-1">
                                                        <TabsTrigger
                                                            value="keyword"
                                                            className={cn(
                                                                "h-8 px-4 text-sm font-medium rounded-lg transition-all",
                                                                searchType === "keyword" && "bg-white dark:bg-slate-700 shadow-sm"
                                                            )}>
                                                            <Search className="w-4 h-4 mr-1.5" />关键词
                                                                                                                                                                                              </TabsTrigger>
                                                        <TabsTrigger
                                                            value="image"
                                                            className={cn(
                                                                "h-8 px-4 text-sm font-medium rounded-lg transition-all",
                                                                searchType === "image" && "bg-white dark:bg-slate-700 shadow-sm"
                                                            )}>
                                                            <Camera className="w-4 h-4 mr-1.5" />图片
                                                                                                                                                                                              </TabsTrigger>
                                                        <TabsTrigger
                                                            value="budget"
                                                            className={cn(
                                                                "h-8 px-4 text-sm font-medium rounded-lg transition-all",
                                                                searchType === "budget" && "bg-white dark:bg-slate-700 shadow-sm"
                                                            )}>
                                                            <Budget className="w-4 h-4 mr-1.5" />预算
                                                            {showBudgetInput && (
                                                                <div className="ml-2 flex items-center">
                                                                    <span className="text-slate-700 dark:text-slate-300 mr-2">不超过</span>
                                                                    <Input
                                                                        type="number"
                                                                        inputMode="decimal"
                                                                        placeholder="金额"
                                                                        value={budgetAmount}
                                                                        onChange={(e) => setBudgetAmount(e.target.value)}
                                                                        className="h-8 w-24 text-sm text-right"
                                                                        min="0"
                                                                        step="0.01"
                                                                    />
                                                                    <span className="text-slate-700 dark:text-slate-300 ml-1">元</span>
                                                                </div>
                                                            )}
                                                                                                                                                                                              </TabsTrigger>
                                                    </TabsList>
                                                </Tabs>
                                            {}
                                            <div className="relative flex-1 flex items-center">
                                                {searchType === "keyword" ? <>
                                                    <Search
                                                        className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400 z-10" />
                                                    <Input
                                                        type="text"
                                                        placeholder="输入商品名称、品牌或型号..."
                                                        value={keyword}
                                                        onChange={e => setKeyword(e.target.value)}
                                                        onFocus={() => setShowSuggestions(true)}
                                                        className="h-12 pl-12 pr-4 text-base border-0 focus-visible:ring-0 bg-transparent flex-grow" />
                                                    {}
                                                    {showSuggestions && !keyword && <div
                                                        className="absolute top-full left-0 right-0 mt-2 bg-white rounded-xl shadow-2xl border border-slate-200 overflow-hidden z-[110]">
                                                        {}
                                                        <div className="p-3 border-b border-slate-100">
                                                            <div className="flex items-center gap-2 mb-2">
                                                                <TrendingUp className="w-4 h-4 text-orange-500" />
                                                                <span className="text-xs font-medium text-slate-500">热门搜索</span>
                                                            </div>
                                                            <div className="flex flex-wrap gap-2">
                                                                {hotSearchKeywords.map(kw => <button
                                                                    key={kw}
                                                                    onClick={() => handleHotKeywordClick(kw)}
                                                                    className="px-3 py-1.5 text-xs bg-slate-100 hover:bg-slate-200 rounded-full transition-colors">
                                                                    {kw}
                                                                </button>)}
                                                            </div>
                                                        </div>
                                                    </div>}
                                                    {}
                                                    {showSuggestions && <div className="fixed inset-0 z-[105]" onClick={() => setShowSuggestions(false)} />}
                                                </> : searchType === "budget" ? <>
                                                    <div className="flex items-center w-full">
                                                        <Search
                                                            className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-slate-400 z-10" />
                                                        <Input
                                                            type="text"
                                                            placeholder="输入商品名称、品牌或型号..."
                                                            value={keyword}
                                                            onChange={e => setKeyword(e.target.value)}
                                                            onFocus={() => setShowSuggestions(true)}
                                                            className="h-12 pl-12 pr-4 text-base border-0 focus-visible:ring-0 bg-transparent flex-grow" />
                                                    </div>
                                                </> : <>
                                                    <div className="flex items-center justify-center h-12 text-slate-500 w-full">
                                                        图片搜索功能开发中...
                                                    </div>
                                                </>}
                                            </div>
                                            {}
                                            <Button
                                                type="submit"
                                                size="lg"
                                                className="h-12 px-8 bg-gradient-to-r from-[#1677ff] to-[#0958d9] hover:from-[#0958d9] hover:to-[#003eb3] shadow-lg hover:shadow-xl transition-all">
                                                <Search className="w-5 h-5 mr-2" />
                                                <span className="hidden sm:inline">搜索</span>
                                            </Button>
                                        </div>
                                    </form>
                                </CardContent>
                            </Card>
                        </div>

                    </div>
                </div>
                {}
                <div className="absolute bottom-0 left-0 w-full">
                    <svg viewBox="0 0 1440 120" fill="none" xmlns="http://www.w3.org/2000/svg">
                        <path
                            d="M0 120L60 110C120 100 240 80 360 70C480 60 600 60 720 65C840 70 960 80 1080 85C1200 90 1320 90 1380 90L1440 90V120H1380C1320 120 1200 120 1080 120C960 120 840 120 720 120C600 120 480 120 360 120C240 120 120 120 60 120H0Z"
                            fill="currentColor"
                            className="text-slate-50 dark:text-slate-900" />
                    </svg>
                </div>
            </section>
            {}
            <section
                className="py-16 md:py-20 bg-slate-50"
                style={{
                    padding: "20px"
                }}>
                <div className="container mx-auto px-4">
                    <div className="text-center mb-12">
                        <Badge
                            variant="outline"
                            className="mb-4 px-4 py-1 text-[#1677ff] border-[#1677ff]/30 bg-[#1677ff]/5"
                            style={{
                                fontSize: "24px"
                            }}>核心功能
                                                                                                </Badge>
                        <h2 className="text-3xl md:text-4xl font-bold mb-4">为什么选择理购？
                                                                                                </h2>
                        <p className="text-muted-foreground max-w-2xl mx-auto text-lg">四大核心能力，全方位守护你的购物权益
                                                                                                </p>
                    </div>
                    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                        {features.map((feature, idx) => {
                            const Icon = feature.icon;

                            return (
                                <Card
                                    key={idx}
                                    className="border-0 bg-white shadow-lg hover:shadow-xl transition-all overflow-hidden group">
                                    <CardContent className="p-6">
                                        <div className="flex items-start gap-5">
                                            <div
                                                className={cn(
                                                    "w-14 h-14 rounded-xl bg-gradient-to-br flex items-center justify-center flex-shrink-0",
                                                    feature.color
                                                )}>
                                                <Icon className="w-7 h-7 text-white" />
                                            </div>
                                            <div className="flex-1">
                                                <h3
                                                    className="text-lg font-bold mb-1 group-hover:text-[#1677ff] transition-colors">
                                                    {feature.title}
                                                </h3>
                                                <p className="text-sm text-slate-600 mb-3">
                                                    {feature.description}
                                                </p>
                                                <ul className="space-y-1.5">
                                                    {feature.details.slice(0, 2).map(
                                                        (detail, dIdx) => <li key={dIdx} className="flex items-start gap-2 text-xs text-slate-500">
                                                            <span className="w-1.5 h-1.5 rounded-full bg-slate-300 mt-1.5 flex-shrink-0" />
                                                            <span>{detail}</span>
                                                        </li>
                                                    )}
                                                </ul>
                                            </div>
                                        </div>
                                    </CardContent>
                                </Card>
                            );
                        })}
                    </div>
                </div>
            </section>
            {}
            <section
                className="py-16 md:py-24 bg-gradient-to-br from-[#1677ff] via-[#0958d9] to-[#003eb3] relative overflow-hidden">
                {}
                <div className="absolute inset-0">
                    <div
                        className="absolute top-0 left-1/4 w-72 h-72 bg-white/10 rounded-full blur-3xl" />
                    <div
                        className="absolute bottom-0 right-1/4 w-96 h-96 bg-blue-400/20 rounded-full blur-3xl" />
                </div>
                <div className="container mx-auto px-4 text-center relative z-10">
                    <div className="max-w-2xl mx-auto">
                        <div
                            className="inline-flex items-center justify-center w-16 h-16 rounded-2xl bg-white/20 backdrop-blur mb-6">
                            <Zap className="w-8 h-8 text-white" />
                        </div>
                        <h2 className="text-3xl md:text-4xl font-bold text-white mb-4">开始明智消费</h2>
                        <p className="text-blue-100 text-lg mb-8">加入理购，开启智能购物新时代，让每一分钱都花在刀刃上
                                                                                                </p>
                        <Button
                            size="lg"
                            asChild
                            className="bg-white text-[#1677ff] hover:bg-blue-50 shadow-xl hover:shadow-2xl transition-all">
                        </Button>
                    </div>
                </div>
            </section>
        </MainLayout>
    );
}
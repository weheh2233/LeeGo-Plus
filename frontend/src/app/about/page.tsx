"use client";
import React, { useEffect, useState } from "react";
import { MainLayout } from "@/components/layout/MainLayout";
import { Card, CardContent } from "@/components/ui/card";
// Badge removed - using custom styled elements

import {
    ShoppingBag,
    Globe,
    Package,
    Users,
    Brain,
    CheckCircle2,
    Star,
    Target,
    Heart,
    Award,
} from "lucide-react";

import { cn } from "@/lib/utils";

const stats = [{
    value: "100+",
    label: "覆盖平台",
    icon: Globe,
    description: "淘宝、天猫、京东、拼多多、苏宁等主流电商平台"
}, {
    value: "1亿+",
    label: "商品数据",
    icon: Package,
    description: "实时同步全网商品信息，价格历史尽在掌握"
}, {
    value: "500万+",
    label: "用户信赖",
    icon: Users,
    description: "累计服务用户数，用户满意度超过95%"
}, {
    value: "98%",
    label: "分析准确率",
    icon: Brain,
    description: "基于大数据和AI算法的智能分析能力"
}];

const values = [{
    icon: Target,
    title: "精准",
    description: "用数据说话，让每一分钱的价值都能被量化"
}, {
    icon: Heart,
    title: "贴心",
    description: "懂你的需求，为你推荐最适合的选择"
}, {
    icon: Award,
    title: "专业",
    description: "深耕电商领域，用专业能力守护消费权益"
}, {
    icon: Star,
    title: "可靠",
    description: "真实可信的分析结果，值得信赖的购物决策"
}];

function AnimatedSection({ children, className = "", delay = 0 }: { children: React.ReactNode; className?: string; delay?: number }) {
    const [isVisible, setIsVisible] = useState(false);
    const delayValue = delay;
    
    useEffect(() => {
        const timer = setTimeout(() => setIsVisible(true), 100 + delayValue);
        return () => clearTimeout(timer);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);
    
    return (
        <div className={`transition-all duration-700 ${isVisible ? 'opacity-100 translate-y-0' : 'opacity-0 translate-y-8'}`}>
            {children}
        </div>
    );
}

function StatCard({ stat, delay }: { stat: typeof stats[0]; delay: number }) {
    const [isVisible, setIsVisible] = useState(false);
    const Icon = stat.icon;
    
    useEffect(() => {
        const timer = setTimeout(() => setIsVisible(true), delay);
        return () => clearTimeout(timer);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);
    
    return (
        <Card className="border-0 bg-white shadow-xl hover:shadow-2xl hover:-translate-y-1 transition-all duration-300">
            <CardContent className="p-6 text-center relative overflow-hidden">
                <div className="absolute top-0 left-0 w-full h-1 bg-gradient-to-r from-[#1677ff] to-[#0958d9] opacity-0 group-hover:opacity-100 transition-opacity" />
                <div className="inline-flex items-center justify-center w-14 h-14 rounded-2xl bg-gradient-to-br from-[#1677ff]/10 to-[#1677ff]/5 mb-4">
                    <Icon className="w-7 h-7 text-[#1677ff]" />
                </div>
                <div className="text-3xl md:text-4xl font-bold text-slate-900 mb-1">
                    {stat.value}
                </div>
                <div className="text-sm font-medium text-[#1677ff] mb-2">
                    {stat.label}
                </div>
                <p className="text-xs text-slate-500">
                    {stat.description}
                </p>
            </CardContent>
        </Card>
    );
}

export default function AboutPage() {
    return (
        <MainLayout>
            {}
            <section
                className="relative overflow-hidden bg-gradient-to-br from-[#1677ff] via-[#0958d9] to-[#003eb3] py-20 md:py-28">
                <div className="absolute inset-0">
                    <div
                        className="absolute top-0 left-0 w-full h-full bg-[url('data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iNDAiIGhlaWdodD0iNDAiIHZpZXdCb3g9IjAgMCA0MCA0MCIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj48ZyBmaWxsPSJub25lIiBmaWxsLXJ1bGU9ImV2ZW5vZGQiPjxwYXRoIGQ9Ik0wIDBoNDB2NDBoLTQweiIvPjxwYXRoIGQ9Ik00MCAyMGgtNDBNMjAgNDB2LTQwIiBzdHJva2U9IiNmZmZmZmYlMjMwMCIgc3Ryb2tlLW9wYWNpdHk9Ii4wNSIvPjwvZz48L3N2Zz4=')] opacity-40" />
                    <div
                        className="absolute top-20 left-10 w-72 h-72 bg-white/10 rounded-full blur-3xl" />
                    <div
                        className="absolute bottom-20 right-10 w-96 h-96 bg-blue-400/20 rounded-full blur-3xl" />
                </div>
                <div className="container mx-auto px-4 text-center relative z-10">
                    <div
                        className="inline-flex items-center gap-2 px-4 py-2 bg-white/20 backdrop-blur rounded-full mb-6">
                        <ShoppingBag className="w-5 h-5 text-white" />
                        <span className="text-sm font-medium text-white">关于理购</span>
                    </div>
                    <h1 className="text-4xl md:text-5xl font-bold text-white mb-6">智能购物，让消费更明智
                                                          </h1>
                    <p className="text-xl text-blue-100 max-w-3xl mx-auto">理购是一款智能购物助手，致力于帮助用户做出更明智的消费决策。
                                                            我们通过AI技术聚合全网商品信息，提供价格对比、风险预警、
                                                            省钱攻略等全方位购物决策支持。
                                                          </p>
                </div>
            </section>
            {}
            <section className="py-16 -mt-8 relative z-20">
                <div className="container mx-auto px-4">
                    <div className="grid grid-cols-2 lg:grid-cols-4 gap-6">
                        {stats.map((stat, idx) => (
                            <StatCard key={idx} stat={stat} delay={200 + idx * 100} />
                        ))}
                    </div>
                </div>
            </section>
            {}
            <section
                className="py-20 bg-gradient-to-b from-slate-50 to-white"
                style={{ padding: "30px" }}>
                <div className="container mx-auto px-4">
                    <div className="max-w-4xl mx-auto text-center">
                        <AnimatedSection>
                            <div className="inline-flex items-center gap-2 mb-6">
                                <div className="w-12 h-px bg-gradient-to-r from-transparent to-[#1677ff]" />
                                <span className="text-sm font-medium text-[#1677ff] uppercase tracking-wider">Our Mission</span>
                                <div className="w-12 h-px bg-gradient-to-l from-transparent to-[#1677ff]" />
                            </div>
                            <h2 className="text-3xl md:text-4xl font-bold mb-8 text-slate-900">
                                让每一分钱都花得明明白白
                            </h2>
                        </AnimatedSection>
                        <AnimatedSection>
                            <p className="text-lg text-slate-600 leading-relaxed">
                                在信息爆炸的时代，消费者面临着前所未有的选择困难。
                                同一件商品，在不同平台、不同店铺，价格可能相差数倍；
                                评价中的&quot;真实好评&quot;，可能是刷出来的假象；
                                标榜的&quot;历史最低价&quot;，也许只是先涨后降的套路。
                            </p>
                            <p className="text-lg text-slate-600 leading-relaxed mt-6">
                                理购的诞生，就是为了解决这些问题。我们相信，
                                好的购物体验，不是让你买更多，而是让你买得更对。
                                通过AI技术，我们将复杂的电商信息变得简单透明，
                                帮助你做出最适合自己的购物决策。
                            </p>
                        </AnimatedSection>
                    </div>
                </div>
            </section>
            {}
            <section
                className="py-20 bg-gradient-to-br from-[#1677ff] via-[#0958d9] to-[#003eb3] relative overflow-hidden"
                style={{ padding: "30px" }}>
                {/* 背景装饰 */}
                <div className="absolute inset-0">
                    <div className="absolute top-0 left-1/4 w-96 h-96 bg-white/5 rounded-full blur-3xl" />
                    <div className="absolute bottom-0 right-1/4 w-72 h-72 bg-blue-400/10 rounded-full blur-3xl" />
                </div>
                <div className="container mx-auto px-4 relative z-10">
                    <AnimatedSection>
                        <div className="text-center mb-16">
                            <div className="inline-flex items-center gap-2 mb-6">
                                <div className="w-12 h-px bg-white/30" />
                                <span className="text-sm font-medium text-white/80 uppercase tracking-wider">Our Values</span>
                                <div className="w-12 h-px bg-white/30" />
                            </div>
                            <h2 className="text-3xl md:text-4xl font-bold mb-4 text-white">
                                我们的承诺
                            </h2>
                        </div>
                    </AnimatedSection>
                    <div className="grid grid-cols-2 lg:grid-cols-4 gap-8">
                        {values.map((value, idx) => {
                            const Icon = value.icon;
                            return (
                                <AnimatedSection key={idx} delay={200 + idx * 100}>
                                    <div className="text-center group">
                                        <div
                                            className="w-20 h-20 rounded-2xl bg-white/10 backdrop-blur-sm flex items-center justify-center mx-auto mb-6 group-hover:bg-white/20 transition-all duration-300 border border-white/20">
                                            <Icon className="w-9 h-9 text-white" />
                                        </div>
                                        <h3 className="text-xl font-bold mb-3 text-white">{value.title}</h3>
                                        <p className="text-sm text-blue-100/80">{value.description}</p>
                                    </div>
                                </AnimatedSection>
                            );
                        })}
                    </div>
                </div>
            </section>
        </MainLayout>
    );
}
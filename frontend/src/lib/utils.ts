// ============================================
// 工具函数
// ============================================
import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

// 格式化价格
export function formatPrice(price: number | undefined): string {
  if (price === undefined || price === null) return '暂无价格';
  return `¥${price.toFixed(2)}`;
}

// 格式化日期
export function formatDate(date: string | undefined): string {
  if (!date) return '暂无数据';
  const d = new Date(date);
  return d.toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

// 相对时间
export function formatRelativeTime(date: string): string {
  const now = new Date();
  const d = new Date(date);
  const diff = now.getTime() - d.getTime();
  
  const seconds = Math.floor(diff / 1000);
  const minutes = Math.floor(seconds / 60);
  const hours = Math.floor(minutes / 60);
  const days = Math.floor(hours / 24);

  if (days > 0) return `${days}天前`;
  if (hours > 0) return `${hours}小时前`;
  if (minutes > 0) return `${minutes}分钟前`;
  return '刚刚';
}

// 防抖函数
export function debounce<T extends (...args: Parameters<T>) => void>(
  func: T,
  delay: number
): (...args: Parameters<T>) => void {
  let timeoutId: ReturnType<typeof setTimeout>;
  return (...args: Parameters<T>) => {
    clearTimeout(timeoutId);
    timeoutId = setTimeout(() => func(...args), delay);
  };
}

// 获取理购等级
export function getLiGouLevel(score: number): { level: string; label: string; color: string } {
  if (score >= 90) return { level: 'S级', label: '强烈推荐', color: 'text-emerald-500' };
  if (score >= 80) return { level: 'A级', label: '推荐', color: 'text-blue-500' };
  if (score >= 60) return { level: 'B级', label: '一般', color: 'text-yellow-500' };
  return { level: 'C级', label: '不建议', color: 'text-red-500' };
}

// 图片占位
export function getPlaceholderImage(text = '暂无图片'): string {
  const svg = `
    <svg xmlns="http://www.w3.org/2000/svg" width="200" height="200" viewBox="0 0 200 200">
      <rect fill="#f3f4f6" width="200" height="200"/>
      <text x="50%" y="50%" text-anchor="middle" dy=".3em" fill="#9ca3af" font-size="14">${text}</text>
    </svg>
  `;
  return `data:image/svg+xml;base64,${btoa(svg)}`;
}

// 截断文本
export function truncateText(text: string, maxLength: number): string {
  if (text.length <= maxLength) return text;
  return text.slice(0, maxLength) + '...';
}

// 获取平台颜色
export function getPlatformColor(platform: string): string {
  const colors: Record<string, string> = {
    taobao: '#FF5000',
    tmall: '#FF6A00',
    jd: '#E42A2A',
    pdd: '#F25C5C',
    suning: '#FF0000',
    gome: '#FF0000',
  };
  return colors[platform.toLowerCase()] || '#1677ff';
}

// 获取平台名称
export function getPlatformName(platform: string): string {
  const names: Record<string, string> = {
    taobao: '淘宝',
    tmall: '天猫',
    jd: '京东',
    pdd: '拼多多',
    suning: '苏宁',
    gome: '国美',
  };
  return names[platform.toLowerCase()] || platform;
}
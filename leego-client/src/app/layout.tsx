import type { Metadata } from 'next';
import '@/app/globals.css';
import { AuthProvider } from '@/contexts/AuthContext';
import { FavoritesProvider } from '@/contexts/FavoritesContext';

export const metadata: Metadata = {
  title: {
    default: '理购 - 智能购物助手',
    template: '%s | 理购',
  },
  description:
    '理购是一款智能购物助手，提供全网价格对比、AI深度分析、消费风险预警等功能，让每一次消费都更加明智。',
  keywords: [
    '理购',
    '智能购物',
    '比价',
    '价格对比',
    'AI分析',
    '购物助手',
    '省钱',
    '消费预警',
  ],
  authors: [{ name: '理购团队' }],
  generator: '理购',
  robots: {
    index: true,
    follow: true,
  },
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="zh-CN">
      <body className={`antialiased`}>
        <AuthProvider>
          <FavoritesProvider>
            {children}
          </FavoritesProvider>
        </AuthProvider>
      </body>
    </html>
  );
}

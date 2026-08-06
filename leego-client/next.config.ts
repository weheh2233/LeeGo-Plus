import type { NextConfig } from 'next';

const nextConfig: NextConfig = {
  // 启用 standalone 输出，用于 Docker 部署
  output: 'standalone',

  serverExternalPackages: ['drizzle-orm'],

  async rewrites() {
    // 容器内使用内部服务名，本地开发使用 localhost
    const apiBaseUrl = process.env.INTERNAL_API_BASE_URL || 'http://localhost:8080';

    return [
      // API代理，解决开发环境下的CORS问题
      // 将 /api/v1/:path* 的请求转发到实际的后端API
      {
        source: '/api/v1/:path*',
        destination: `${apiBaseUrl}/api/v1/:path*`,
      },
    ];
  },
  
  images: {
    remotePatterns: [
      {
        protocol: 'https',
        hostname: 'picsum.photos',
      },
      {
        protocol: 'https',
        hostname: 'cdn.pixabay.com',
      },
      // 添加其他允许的图片域名
      {
        protocol: 'https',
        hostname: 'avatars.githubusercontent.com',
      },
      {
        protocol: 'https',
        hostname: 'ui-avatars.com',
      },
      {
        protocol: 'https',
        hostname: process.env.SUPABASE_BUCKET_NAME ? `${process.env.SUPABASE_URL?.replace('https://', '')}` : 'example.com',
      },
    ],
  },
};

export default nextConfig;
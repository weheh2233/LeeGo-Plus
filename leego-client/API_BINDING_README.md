# 理购(LeeGo) - 智能购物助手 前后端数据绑定配置

## 项目概述

本项目实现了前端React/Next.js应用与后端Spring Boot服务之间的数据绑定，支持完整的用户管理、商品搜索、AI分析和用户行为追踪功能。

## 环境配置

### 1. 后端服务

确保后端服务运行在 `http://localhost:8080` 端口

### 2. 前端环境变量

项目中已包含 `.env.local` 文件配置：

```env
# API Configuration
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080/api/v1
NEXT_PUBLIC_USE_REAL_API=true

# Development settings
NODE_ENV=development
```

## API服务架构

### 1. ApiService类

统一管理所有API服务：

- `ApiService.User` - 用户中心模块
- `ApiService.Product` - 商品分析模块  
- `ApiService.Behavior` - 用户行为模块

### 2. API代理机制

为了解决开发环境中的CORS问题，实现了API代理：

- 前端请求 → Next.js API路由 → 后端服务
- 代理路由: `/api/proxy`

## 主要功能实现

### 1. 用户认证
- 登录/登出
- Token管理
- 个人信息管理

### 2. 商品搜索
- AI智能搜索
- 多平台价格对比
- 商品推荐

### 3. AI分析
- 同步分析
- 流式分析(SSE)

### 4. 用户行为
- 收藏管理
- 浏览历史
- 反馈提交

## 使用示例

```typescript
import { ApiService } from '@/services/ApiService';

// 用户登录
const loginResponse = await ApiService.User.login({
  account: 'username',
  password: 'password'
});

// 商品搜索
const searchResponse = await ApiService.Product.searchProducts({
  keyword: '手机',
  pageNum: 1,
  pageSize: 10
});

// 添加收藏
const favoriteResponse = await ApiService.Behavior.addFavorite({
  productId: '123',
  productName: '商品名称',
  productImage: 'image_url'
});
```

## 部署说明

### 开发环境
```bash
npm run dev
```

### 生产环境
```bash
npm run build
npm run start
```

## 注意事项

1. 确保后端服务在8080端口运行
2. 在生产环境中调整API_BASE_URL
3. 合理配置CORS策略
4. 妥善处理认证和授权
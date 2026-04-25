# 理购(LeeGo) - 前后端连接配置指南

## 重要说明

前端页面路由和后端API端点是不同的概念：
- **前端页面路由**: `/login` - 用户访问登录页面的URL
- **后端API端点**: `/api/v1/user/login` - 登录功能的实际API接口

## 后端服务配置

确保后端服务运行在 `http://localhost:8080`

## 环境变量配置

项目已配置 `.env.local` 文件：

```env
# API Configuration
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080/api/v1
NEXT_PUBLIC_USE_REAL_API=true

# Development settings
NODE_ENV=development
```

## API代理配置

Next.js应用已配置API代理以解决CORS问题：

```typescript
// next.config.ts
async rewrites() {
  return [
    {
      source: '/api/v1/:path*',
      destination: 'http://localhost:8080/api/v1/:path*',
    },
  ]
},
```

## 登录功能API调用

### 密码登录
```typescript
await login(account, password, 1); // loginType = 1 表示密码登录
```

### 验证码登录
```typescript
await login(phone, smsCode, 2); // loginType = 2 表示验证码登录
```

### 后端API期望的请求格式
```json
{
  "loginType": 1,
  "account": "用户名或手机号",
  "password": "密码"  // 或 "smsCode": "验证码"
}
```

## 常见问题排查

1. **确保后端服务运行**: 检查 `http://localhost:8080` 是否可以访问
2. **检查环境变量**: 确保 `NEXT_PUBLIC_USE_REAL_API=true`
3. **API代理**: Next.js代理会自动将 `/api/v1/*` 请求转发到后端
4. **CORS问题**: 通过代理路由解决跨域问题

## 验证连接

如果登录按钮点击后没有任何反应，可能的原因：
1. 后端服务未启动
2. 环境变量配置不正确
3. 网络连接问题

可以通过浏览器开发者工具的Network标签查看API请求是否发出。
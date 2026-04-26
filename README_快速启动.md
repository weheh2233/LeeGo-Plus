# LeeGo 项目 - 5分钟快速启动

## 🚀 超快速启动（3个命令）

```bash
# 1. 复制配置文件
cp .env.example .env

# 2. 编辑 .env 文件，填入你的 DASHSCOPE_API_KEY
# DASHSCOPE_API_KEY=sk-your-api-key-here

# 3. 一键启动
docker-compose up -d
```

访问 http://localhost:3000 即可使用！

---

## 📋 详细步骤

### 第1步：准备环境

确保已安装：
- ✅ Docker Desktop (Windows/Mac) 或 Docker Engine (Linux)
- ✅ 至少 8GB 内存
- ✅ 至少 10GB 磁盘空间

检查 Docker：
```bash
docker --version
docker compose version
```

### 第2步：获取 API Key

1. 访问 https://dashscope.console.aliyun.com/
2. 登录阿里云账号
3. 创建 API Key
4. 复制 Key

### 第3步：配置项目

```bash
# 复制配置模板
cp .env.example .env

# 编辑 .env 文件
# Windows: notepad .env
# Mac/Linux: nano .env 或 vim .env
```

修改以下配置：
```env
DASHSCOPE_API_KEY=sk-你的API密钥
```

### 第4步：启动服务

```bash
# 启动所有服务
docker-compose up -d

# 查看启动进度
docker-compose logs -f
```

等待 2-3 分钟，看到以下日志表示启动成功：
```
✓ Ready in XXms  (前端)
Started LeegoWebApplication in X.XXX seconds  (后端)
```

### 第5步：验证

打开浏览器访问：
- **前端页面**：http://localhost:3000
- **后端API**：http://localhost:8080

测试发送验证码：
```bash
curl http://localhost:8080/api/v1/user/sms/send \
  -H "Content-Type: application/json" \
  -d '{"phone":"13800138000","type":2}'
```

应该返回：
```json
{"code":200,"message":"验证码已发送","data":{"smsCode":"xxxxxx"}}
```

---

## 🛠️ 常用命令

### 查看服务状态
```bash
docker-compose ps
```

### 查看日志
```bash
# 所有服务
docker-compose logs -f

# 单个服务
docker-compose logs -f backend
docker-compose logs -f frontend
```

### 重启服务
```bash
# 全部重启
docker-compose restart

# 单个服务
docker-compose restart backend
```

### 停止服务
```bash
docker-compose down
```

### 重新构建
```bash
docker-compose up -d --build
```

### 清理数据（谨慎使用）
```bash
docker-compose down -v
```

---

## ❓ 遇到问题？

### 端口被占用
修改 `.env` 文件：
```env
FRONTEND_PORT=3001
BACKEND_PORT=8081
MYSQL_PORT=3308
```

### 容器启动失败
```bash
# 查看详细日志
docker-compose logs backend
docker-compose logs frontend

# 重新构建并启动
docker-compose up -d --build
```

### 前端无法连接后端
✅ 已修复！确保使用最新代码（包含 CORS 配置）。

### 需要帮助？
1. 查看完整文档：[快速部署指南.md](./快速部署指南.md)
2. 查看日志：`docker-compose logs -f`
3. 检查容器状态：`docker ps`

---

## 🎯 下一步

- 📖 阅读完整文档：[快速部署指南.md](./快速部署指南.md)
- 🔍 探索功能：http://localhost:3000
- 💻 查看源码：了解项目架构
- 📤 推送镜像：参考文档中的镜像推送章节

---

**祝使用愉快！** 🎉

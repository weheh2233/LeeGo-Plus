# 理购(LeeGo) Docker 部署指南

## 📋 目录

- [前置要求](#前置要求)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [部署命令](#部署命令)
- [镜像仓库推送](#镜像仓库推送)
- [常见问题](#常见问题)

---

## 前置要求

### 1. 安装 Docker

**Windows:**
- 下载并安装 [Docker Desktop for Windows](https://docs.docker.com/desktop/install/windows-install/)
- 确保 WSL 2 已启用

**Linux:**
```bash
# Ubuntu/Debian
curl -fsSL https://get.docker.com | sh
sudo systemctl start docker
# 不要执行 sudo systemctl enable docker，避免把 Docker 设为开机自启

# 安装 Docker Compose
sudo curl -L "https://github.com/docker/compose/releases/latest/download/docker-compose-$(uname -s)-$(uname -m)" -o /usr/local/bin/docker-compose
sudo chmod +x /usr/local/bin/docker-compose
```

**macOS:**
- 下载并安装 [Docker Desktop for Mac](https://docs.docker.com/desktop/install/mac-install/)

### 2. 获取阿里云 DashScope API Key

1. 访问 [阿里云 DashScope 控制台](https://dashscope.console.aliyun.com/)
2. 注册/登录账号
3. 创建 API Key
4. 将新 Key 只写入服务器上的 `.env` 文件，不要提交到 Git、文档或聊天记录

如果 Key 曾经出现在仓库、日志或截图中，先在控制台撤销旧 Key，再生成新 Key。轮换完成后再部署。

---

## 快速开始

### Windows (PowerShell)

```powershell
# 1. 复制环境变量配置文件
Copy-Item .env.example .env

# 2. 编辑 .env 文件，配置 DASHSCOPE_API_KEY
notepad .env

# 3. 一键启动所有服务
.\deploy.ps1 start
```

### Linux/macOS (Bash)

```bash
# 1. 复制环境变量配置文件
cp .env.example .env

# 2. 编辑 .env 文件，配置 DASHSCOPE_API_KEY
vim .env

# 3. 添加执行权限
chmod +x deploy.sh

# 4. 一键启动所有服务
./deploy.sh start
```

### 使用 Docker Compose 直接启动

```bash
# 确保已配置 .env 文件
docker compose up -d --build
```

---

## 配置说明

### 环境变量 (.env 文件)

```bash
# 数据库配置
MYSQL_ROOT_PASSWORD=1234          # MySQL root 密码
MYSQL_DATABASE=leego              # 数据库名称
MYSQL_PORT=3307                   # MySQL 外部映射端口

# Redis 配置
REDIS_PASSWORD=123456             # Redis 密码
REDIS_PORT=6379                   # Redis 外部映射端口

# 后端配置
BACKEND_PORT=8080                 # 后端服务端口
DASHSCOPE_API_KEY=your_key_here   # 阿里云 DashScope API Key（必需）

# 前端配置
FRONTEND_PORT=3000                # 前端服务端口
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080/api/v1  # 前端访问后端的地址
```

### 重要配置项说明

#### 1. DASHSCOPE_API_KEY
- **必须配置**，否则 AI 功能无法使用
- 获取地址：https://dashscope.console.aliyun.com/
- 只填写控制台新生成的 Key，不要在仓库中保存真实值

**配置方式：**

```bash
DASHSCOPE_API_KEY=<new-key-from-dashscope-console>
```

#### 2. NEXT_PUBLIC_API_BASE_URL
- **本地部署**: `http://localhost:8080/api/v1`
- **服务器部署**: `http://你的服务器IP:8080/api/v1` 或使用域名
- 前端通过此地址访问后端 API

#### 3. 端口配置
默认端口映射：
- 前端: 3000
- 后端: 8080
- MySQL: 3307
- Redis: 6379

如需修改，编辑 `.env` 文件中的端口配置。

---

## 部署命令

### Windows PowerShell

```powershell
# 启动所有服务
.\deploy.ps1 start

# 停止所有服务
.\deploy.ps1 stop

# 重启所有服务
.\deploy.ps1 restart

# 查看服务状态
.\deploy.ps1 status

# 查看日志
.\deploy.ps1 logs              # 查看所有日志
.\deploy.ps1 logs backend      # 查看后端日志
.\deploy.ps1 logs frontend     # 查看前端日志

# 构建镜像
.\deploy.ps1 build

# 清理所有数据（包括数据库）
.\deploy.ps1 clean

# 推送镜像到仓库
.\deploy.ps1 push

# 从仓库拉取镜像
.\deploy.ps1 pull
```

### Linux/macOS Bash

```bash
# 启动所有服务
./deploy.sh start

# 停止所有服务
./deploy.sh stop

# 重启所有服务
./deploy.sh restart

# 查看服务状态
./deploy.sh status

# 查看日志
./deploy.sh logs              # 查看所有日志
./deploy.sh logs backend      # 查看后端日志
./deploy.sh logs frontend     # 查看前端日志

# 构建镜像
./deploy.sh build

# 清理所有数据（包括数据库）
./deploy.sh clean

# 推送镜像到仓库
./deploy.sh push

# 从仓库拉取镜像
./deploy.sh pull
```

---

## 镜像仓库推送

### 配置镜像仓库

在 `.env` 文件中添加：

```bash
# Docker Hub（官方）示例
DOCKER_REGISTRY=docker.io
DOCKER_NAMESPACE=your-username    # 替换为你的 Docker Hub 用户名
IMAGE_TAG=latest

# 阿里云容器镜像服务示例
# DOCKER_REGISTRY=registry.cn-hangzhou.aliyuncs.com
# DOCKER_NAMESPACE=your-namespace
# IMAGE_TAG=latest

# 腾讯云容器镜像服务示例
# DOCKER_REGISTRY=ccr.ccs.tencentyun.com
# DOCKER_NAMESPACE=your-namespace
# IMAGE_TAG=latest
```

### 推送流程

```bash
# 1. 登录 Docker Hub
docker login docker.io
# 输入你的 Docker Hub 用户名和密码

# 2. 构建镜像
./deploy.sh build

# 3. 推送镜像
./deploy.sh push
```

### 拉取并运行

```bash
# 1. 拉取镜像
./deploy.sh pull

# 2. 启动服务
./deploy.sh start
```

---

## 服务访问

启动成功后，可通过以下地址访问：

- **前端页面**: http://localhost:3000
- **后端 API**: http://localhost:8080
- **API 文档**: http://localhost:8080/swagger-ui.html (如果配置了 Swagger)
- **MySQL**: localhost:3307 (用户名: root, 密码: 1234)
- **Redis**: localhost:6379 (密码: 123456)

---

## 常见问题

### 1. 端口被占用

**错误信息**: `port is already allocated`

**解决方案**: 修改 `.env` 文件中的端口配置

```bash
MYSQL_PORT=3308    # 改为其他可用端口
BACKEND_PORT=8081
FRONTEND_PORT=3001
```

### 2. Docker 构建失败

**问题**: Maven 依赖下载失败

**解决方案**:
```bash
# 清理 Docker 缓存
docker system prune -a

# 重新构建
docker compose build --no-cache
```

### 3. 前端无法连接后端

**问题**: 前端页面显示网络错误

**解决方案**:
1. 检查 `NEXT_PUBLIC_API_BASE_URL` 配置是否正确
2. 如果是服务器部署，确保使用服务器的公网 IP 或域名
3. 检查防火墙是否开放了对应端口

```bash
# 查看后端日志
docker compose logs backend

# 查看前端日志
docker compose logs frontend
```

### 4. 数据库初始化失败

**问题**: 表结构未创建

**解决方案**:
```bash
# 查看 MySQL 日志
docker compose logs mysql

# 生产环境不要用 down -v；它会删除 MySQL、Redis 和 Elasticsearch 数据卷
# 只有在明确要丢弃本地数据并重新初始化时才执行：
docker compose down -v
docker compose up -d --build
```

### 5. AI 功能不可用

**问题**: DashScope API 调用失败

**解决方案**:
1. 检查 `DASHSCOPE_API_KEY` 是否正确配置
2. 确认 API Key 是否有足够的配额
3. 查看后端日志确认错误信息

```bash
docker compose logs backend | grep -i dashscope
```

### 6. 内存不足

**问题**: Docker 容器因内存不足被杀死

**解决方案**: 调整 JVM 参数（在 `docker-compose.yml` 中）

```yaml
environment:
  JAVA_OPTS: -Xms256m -Xmx512m -XX:+UseG1GC
```

---

## 生产环境建议

### 1. 安全配置

- 修改默认密码（MySQL、Redis）
- 使用 HTTPS（配置 Nginx 反向代理）
- 限制数据库和 Redis 的外部访问

### 2. 性能优化

- 增加 JVM 堆内存（根据服务器配置）
- 配置 Redis 持久化策略
- 使用 SSD 存储 Docker 数据卷

### 3. 备份策略

Compose 会通过 `mysql-backup` 服务每天创建一个压缩的 MySQL 逻辑备份，
默认保留 7 天，文件写入宿主机的 `./backups/mysql` 目录。

```bash
# 查看备份服务状态和日志
docker compose ps mysql-backup
docker compose logs --tail=100 mysql-backup

# 手动创建一次 MySQL 备份
docker compose exec mysql-backup /bin/sh -c \
  'mysqldump --host=mysql --user=root --single-transaction --routines --events --triggers --hex-blob "$MYSQL_DATABASE" | gzip > /backups/manual_$(date +%Y%m%d_%H%M%S).sql.gz'

# 从备份恢复（先确认目标数据库和备份文件）
gunzip -c ./backups/mysql/leego_YYYYMMDD_HHMMSS.sql.gz | \
  docker compose exec -T mysql sh -c \
  'mysql -u root -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"'
```

Docker volume 只提供本机持久化，不等于备份。上线后应把 `./backups/mysql` 定期复制到另一台机器或对象存储，
并至少做一次恢复演练。

### 4. 更新与数据安全

拉取代码并更新服务时使用：

```bash
docker compose up -d --build
docker compose ps
docker compose logs --tail=100 backend
```

不要把 `docker compose down -v` 用作日常更新命令；它会删除数据卷。

### 5. 监控和日志

```bash
# 实时查看日志
docker compose logs -f

# 查看资源使用情况
docker stats

# 导出日志
docker compose logs > logs.txt
```

---

## 技术支持

如遇到问题，请提供以下信息：

1. 操作系统和 Docker 版本
   ```bash
   docker --version
   docker compose version
   ```

2. 服务日志
   ```bash
   docker compose logs > logs.txt
   ```

3. 环境变量配置（隐藏敏感信息）
   ```bash
   cat .env | grep -v "PASSWORD\|KEY"
   ```

---

## 更新日志

- **v1.0.0** (2026-04-26)
  - 初始版本发布
  - 支持前后端一体化部署
  - 包含 MySQL、Redis、Backend、Frontend 四个服务
  - 提供一键部署脚本

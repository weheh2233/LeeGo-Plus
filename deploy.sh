#!/bin/bash

# ============================================
# 理购(LeeGo) Docker 一键部署脚本
# ============================================

set -e

echo "========================================="
echo "  理购(LeeGo) Docker 部署工具"
echo "========================================="
echo ""

# 检查 .env 文件是否存在
if [ ! -f .env ]; then
    echo "⚠️  警告: .env 文件不存在"
    echo "正在从 .env.example 创建 .env 文件..."
    cp .env.example .env
    echo "✅ 已创建 .env 文件，请编辑该文件配置环境变量"
    echo ""
    echo "特别是需要配置:"
    echo "  - DASHSCOPE_API_KEY (阿里云 DashScope API Key)"
    echo "  - NEXT_PUBLIC_API_BASE_URL (前端访问后端的地址)"
    echo ""
    read -p "按回车键继续，或 Ctrl+C 退出编辑 .env 文件..."
fi

# 检查 Docker 是否安装
if ! command -v docker &> /dev/null; then
    echo "❌ 错误: Docker 未安装"
    echo "请先安装 Docker: https://docs.docker.com/get-docker/"
    exit 1
fi

# 检查 Docker Compose 是否安装
if ! command -v docker-compose &> /dev/null && ! docker compose version &> /dev/null; then
    echo "❌ 错误: Docker Compose 未安装"
    echo "请先安装 Docker Compose: https://docs.docker.com/compose/install/"
    exit 1
fi

echo "✅ Docker 环境检查通过"
echo ""

# 定义命令（兼容新旧版本的 Docker Compose）
if docker compose version &> /dev/null; then
    DOCKER_COMPOSE="docker compose"
else
    DOCKER_COMPOSE="docker-compose"
fi

# 解析命令行参数
ACTION=${1:-start}

case $ACTION in
    start|up)
        echo "🚀 启动所有服务..."
        $DOCKER_COMPOSE up -d --build
        echo ""
        echo "✅ 服务启动成功！"
        echo ""
        echo "📋 服务访问地址："
        echo "  - 前端: http://localhost:3000"
        echo "  - 后端: http://localhost:8080"
        echo "  - MySQL: localhost:3307"
        echo "  - Redis: localhost:6379"
        echo ""
        echo "📝 查看日志: $DOCKER_COMPOSE logs -f"
        echo "🛑 停止服务: $DOCKER_COMPOSE down"
        ;;
    
    stop|down)
        echo "🛑 停止所有服务..."
        $DOCKER_COMPOSE down
        echo "✅ 服务已停止"
        ;;
    
    restart)
        echo "🔄 重启所有服务..."
        $DOCKER_COMPOSE down
        $DOCKER_COMPOSE up -d --build
        echo "✅ 服务重启成功"
        ;;
    
    logs)
        echo "📋 查看服务日志..."
        $DOCKER_COMPOSE logs -f ${2:-}
        ;;
    
    status)
        echo "📊 服务状态："
        $DOCKER_COMPOSE ps
        ;;
    
    clean)
        echo "🧹 清理所有容器、网络和卷..."
        read -p "⚠️  此操作将删除所有数据，确认继续？(y/N): " confirm
        if [ "$confirm" = "y" ] || [ "$confirm" = "Y" ]; then
            $DOCKER_COMPOSE down -v --remove-orphans
            echo "✅ 清理完成"
        else
            echo "❌ 操作已取消"
        fi
        ;;
    
    build)
        echo "🔨 构建镜像..."
        $DOCKER_COMPOSE build --no-cache
        echo "✅ 镜像构建完成"
        ;;
    
    push)
        echo "📤 推送镜像到仓库..."
        if [ -z "$DOCKER_REGISTRY" ] || [ -z "$DOCKER_NAMESPACE" ]; then
            echo "❌ 错误: 请在 .env 文件中配置 DOCKER_REGISTRY 和 DOCKER_NAMESPACE"
            exit 1
        fi
        
        IMAGE_TAG=${IMAGE_TAG:-latest}
        
        # 标记并推送后端镜像
        echo "推送后端镜像..."
        docker tag leegoweb-backend:latest ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}
        docker push ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}
        
        # 标记并推送前端镜像
        echo "推送前端镜像..."
        docker tag leegoweb-frontend:latest ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}
        docker push ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}
        
        echo "✅ 镜像推送完成"
        ;;
    
    pull)
        echo "📥 从仓库拉取镜像..."
        if [ -z "$DOCKER_REGISTRY" ] || [ -z "$DOCKER_NAMESPACE" ]; then
            echo "❌ 错误: 请在 .env 文件中配置 DOCKER_REGISTRY 和 DOCKER_NAMESPACE"
            exit 1
        fi
        
        IMAGE_TAG=${IMAGE_TAG:-latest}
        
        docker pull ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}
        docker pull ${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}
        
        echo "✅ 镜像拉取完成"
        ;;
    
    *)
        echo "❌ 未知命令: $ACTION"
        echo ""
        echo "可用命令："
        echo "  ./deploy.sh start     - 启动所有服务"
        echo "  ./deploy.sh stop      - 停止所有服务"
        echo "  ./deploy.sh restart   - 重启所有服务"
        echo "  ./deploy.sh logs      - 查看日志"
        echo "  ./deploy.sh status    - 查看服务状态"
        echo "  ./deploy.sh clean     - 清理所有数据"
        echo "  ./deploy.sh build     - 构建镜像"
        echo "  ./deploy.sh push      - 推送镜像到仓库"
        echo "  ./deploy.sh pull      - 从仓库拉取镜像"
        exit 1
        ;;
esac

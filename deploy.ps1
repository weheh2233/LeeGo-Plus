# ============================================
# LeeGo Docker Deployment Script (PowerShell)
# ============================================

$ErrorActionPreference = "Stop"

Write-Host "=========================================" -ForegroundColor Cyan
Write-Host "  LeeGo Docker Deployment Tool" -ForegroundColor Cyan
Write-Host "=========================================" -ForegroundColor Cyan
Write-Host ""

# Check if .env file exists
if (-Not (Test-Path ".env")) {
    Write-Host "Warning: .env file not found" -ForegroundColor Yellow
    Write-Host "Creating .env from .env.example..." -ForegroundColor Yellow
    Copy-Item ".env.example" ".env"
    Write-Host "Created .env file, please edit it to configure environment variables" -ForegroundColor Green
    Write-Host ""
    Write-Host "Required configurations:" -ForegroundColor Yellow
    Write-Host "  - DASHSCOPE_API_KEY (Aliyun DashScope API Key)" -ForegroundColor White
    Write-Host "  - NEXT_PUBLIC_API_BASE_URL (Frontend access backend URL)" -ForegroundColor White
    Write-Host ""
    Read-Host "Press Enter to continue, or close this window to edit .env file"
}

# Check if Docker is installed
try {
    docker --version | Out-Null
} catch {
    Write-Host "Error: Docker not installed" -ForegroundColor Red
    Write-Host "Please install Docker Desktop first" -ForegroundColor Yellow
    exit 1
}

# Check if Docker Compose is installed
try {
    docker compose version | Out-Null
    $DOCKER_COMPOSE = "docker compose"
} catch {
    try {
        docker-compose --version | Out-Null
        $DOCKER_COMPOSE = "docker-compose"
    } catch {
        Write-Host "Error: Docker Compose not installed" -ForegroundColor Red
        exit 1
    }
}

Write-Host "Docker environment check passed" -ForegroundColor Green
Write-Host ""

# Parse command line arguments
$ACTION = if ($args.Count -gt 0) { $args[0] } else { "start" }

switch ($ACTION) {
    "start" {
        Write-Host "Starting all services..." -ForegroundColor Cyan
        Invoke-Expression "$DOCKER_COMPOSE up -d --build"
        Write-Host ""
        Write-Host "Services started successfully!" -ForegroundColor Green
        Write-Host ""
        Write-Host "Service URLs:" -ForegroundColor Cyan
        Write-Host "  - Frontend: http://localhost:3000" -ForegroundColor White
        Write-Host "  - Backend: http://localhost:8080" -ForegroundColor White
        Write-Host "  - MySQL: localhost:3307" -ForegroundColor White
        Write-Host "  - Redis: localhost:6379" -ForegroundColor White
        Write-Host ""
        Write-Host "View logs: $DOCKER_COMPOSE logs -f" -ForegroundColor Yellow
        Write-Host "Stop services: $DOCKER_COMPOSE down" -ForegroundColor Yellow
    }
    
    "stop" {
        Write-Host "Stopping all services..." -ForegroundColor Cyan
        Invoke-Expression "$DOCKER_COMPOSE down"
        Write-Host "Services stopped" -ForegroundColor Green
    }
    
    "restart" {
        Write-Host "Restarting all services..." -ForegroundColor Cyan
        Invoke-Expression "$DOCKER_COMPOSE down"
        Invoke-Expression "$DOCKER_COMPOSE up -d --build"
        Write-Host "Services restarted" -ForegroundColor Green
    }
    
    "logs" {
        Write-Host "Viewing service logs..." -ForegroundColor Cyan
        $SERVICE = if ($args.Count -gt 1) { $args[1] } else { "" }
        Invoke-Expression "$DOCKER_COMPOSE logs -f $SERVICE"
    }
    
    "status" {
        Write-Host "Service Status:" -ForegroundColor Cyan
        Invoke-Expression "$DOCKER_COMPOSE ps"
    }
    
    "clean" {
        Write-Host "Cleaning all containers, networks and volumes..." -ForegroundColor Cyan
        $confirm = Read-Host "This will delete all data, continue? (y/N)"
        if ($confirm -eq "y" -or $confirm -eq "Y") {
            Invoke-Expression "$DOCKER_COMPOSE down -v --remove-orphans"
            Write-Host "Cleanup completed" -ForegroundColor Green
        } else {
            Write-Host "Operation cancelled" -ForegroundColor Red
        }
    }
    
    "build" {
        Write-Host "Building images..." -ForegroundColor Cyan
        Invoke-Expression "$DOCKER_COMPOSE build --no-cache"
        Write-Host "Images built successfully" -ForegroundColor Green
    }
    
    "push" {
        Write-Host "Pushing images to registry..." -ForegroundColor Cyan
        
        # Read configuration from .env file
        $envContent = Get-Content ".env" | Where-Object { $_ -notmatch "^\s*#" -and $_ -match "=" }
        $envVars = @{}
        foreach ($line in $envContent) {
            $parts = $line.Split("=", 2)
            $envVars[$parts[0].Trim()] = $parts[1].Trim()
        }
        
        $DOCKER_REGISTRY = $envVars["DOCKER_REGISTRY"]
        $DOCKER_NAMESPACE = $envVars["DOCKER_NAMESPACE"]
        $IMAGE_TAG = if ($envVars["IMAGE_TAG"]) { $envVars["IMAGE_TAG"] } else { "latest" }
        
        if (-not $DOCKER_REGISTRY -or -not $DOCKER_NAMESPACE) {
            Write-Host "Error: Please configure DOCKER_REGISTRY and DOCKER_NAMESPACE in .env file" -ForegroundColor Red
            exit 1
        }
        
        # Tag and push backend image
        Write-Host "Pushing backend image..." -ForegroundColor Yellow
        docker tag leegoweb-backend:latest "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}"
        docker push "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}"
        
        # Tag and push frontend image
        Write-Host "Pushing frontend image..." -ForegroundColor Yellow
        docker tag leegoweb-frontend:latest "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}"
        docker push "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}"
        
        Write-Host "Images pushed successfully" -ForegroundColor Green
    }
    
    "pull" {
        Write-Host "Pulling images from registry..." -ForegroundColor Cyan
        
        # Read configuration from .env file
        $envContent = Get-Content ".env" | Where-Object { $_ -notmatch "^\s*#" -and $_ -match "=" }
        $envVars = @{}
        foreach ($line in $envContent) {
            $parts = $line.Split("=", 2)
            $envVars[$parts[0].Trim()] = $parts[1].Trim()
        }
        
        $DOCKER_REGISTRY = $envVars["DOCKER_REGISTRY"]
        $DOCKER_NAMESPACE = $envVars["DOCKER_NAMESPACE"]
        $IMAGE_TAG = if ($envVars["IMAGE_TAG"]) { $envVars["IMAGE_TAG"] } else { "latest" }
        
        if (-not $DOCKER_REGISTRY -or -not $DOCKER_NAMESPACE) {
            Write-Host "Error: Please configure DOCKER_REGISTRY and DOCKER_NAMESPACE in .env file" -ForegroundColor Red
            exit 1
        }
        
        docker pull "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-backend:${IMAGE_TAG}"
        docker pull "${DOCKER_REGISTRY}/${DOCKER_NAMESPACE}/leego-frontend:${IMAGE_TAG}"
        
        Write-Host "Images pulled successfully" -ForegroundColor Green
    }
    
    default {
        Write-Host "Unknown command: $ACTION" -ForegroundColor Red
        Write-Host ""
        Write-Host "Available commands:" -ForegroundColor Cyan
        Write-Host "  .\deploy.ps1 start     - Start all services" -ForegroundColor White
        Write-Host "  .\deploy.ps1 stop      - Stop all services" -ForegroundColor White
        Write-Host "  .\deploy.ps1 restart   - Restart all services" -ForegroundColor White
        Write-Host "  .\deploy.ps1 logs      - View logs" -ForegroundColor White
        Write-Host "  .\deploy.ps1 status    - View service status" -ForegroundColor White
        Write-Host "  .\deploy.ps1 clean     - Clean all data" -ForegroundColor White
        Write-Host "  .\deploy.ps1 build     - Build images" -ForegroundColor White
        Write-Host "  .\deploy.ps1 push      - Push images to registry" -ForegroundColor White
        Write-Host "  .\deploy.ps1 pull      - Pull images from registry" -ForegroundColor White
        exit 1
    }
}

## IDEA 本地开发配置指南

### 运行配置清单

1. **Main class**: `com.leego.leegoweb.LeegoWebApplication`

2. **Active profiles**: `dev`

3. **环境变量**：
   ```
   DASHSCOPE_API_KEY=sk-你的密钥
   SPRING_PROFILES_ACTIVE=dev
   ```

4. **数据库连接**（自动使用 application-dev.yml）：
   - MySQL: `localhost:3308`
   - Redis: `localhost:6380`

### 启动验证

启动后访问：
- 健康检查：http://localhost:8080/actuator/health
- API 测试：http://localhost:8080/api/v1/product/search

### 常见问题

**Q: 启动报错 "connection refused 3308"**
- 确认 Docker MySQL 容器运行中：`docker ps | grep mysql`
- 检查端口映射：`docker port leego-mysql`

**Q: Redis 连接失败**
- 确认 Docker Redis 容器运行中：`docker ps | grep redis`
- 检查密码是否为 `123456`

**Q: DashScope API 报错**
- 如果没有密钥，可以先注释掉 AI 相关的初始化代码
- 或者去 https://dashscope.console.aliyun.com/ 申请免费密钥

### Maven 依赖

如果 IDEA 提示依赖问题，执行：
```bash
cd leego-parent
mvn clean install -DskipTests
```

### 端口占用

如果 8080 端口被占用，在 `application-dev.yml` 中修改：
```yaml
server:
  port: 8081
```

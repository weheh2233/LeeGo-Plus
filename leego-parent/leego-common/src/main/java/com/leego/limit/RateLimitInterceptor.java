package com.leego.limit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.result.Result;
import com.leego.utils.ClientIp;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.time.LocalDate;
import java.util.function.Predicate;

/**
 * 按接口策略限流：令牌桶管速率，日配额可按策略启用。
 * 必须注册在 JWT 拦截器之后，否则拿不到 userId。
 */
@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitService rateLimitService;
    private final ObjectMapper objectMapper;

    /** dailyLimit=0 表示该接口只限速不限量。 */
    private enum Policy {
        CHAT("chat", 10, 10 / 60.0, 0, path -> path.equals("/api/v1/chat")),
        SEARCH("search", 30, 0.5, 0, path -> path.equals("/api/v1/product/search")),
        ANALYZE("analyze", 5, 5 / 60.0, 0, path -> path.startsWith("/api/v1/product/analyze")),
        SESSION("session", 10, 10 / 60.0, 0,
                path -> path.startsWith("/api/v1/analysis-sessions/") && path.endsWith("/messages"));

        private final String name;
        private final int capacity;
        private final double ratePerSecond;
        private final int dailyLimit;
        private final Predicate<String> matcher;

        Policy(String name, int capacity, double ratePerSecond, int dailyLimit, Predicate<String> matcher) {
            this.name = name;
            this.capacity = capacity;
            this.ratePerSecond = ratePerSecond;
            this.dailyLimit = dailyLimit;
            this.matcher = matcher;
        }

        static Policy of(String path) {
            for (Policy policy : values()) {
                if (policy.matcher.test(path)) {
                    return policy;
                }
            }
            return null;
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        // SSE 结束时容器会再派发一次 ASYNC；重复限流会多扣一个令牌，
        // 而且此时流已经开始写，再写 429 会抛 getOutputStream() already called
        if (request.getDispatcherType() != DispatcherType.REQUEST) {
            return true;
        }

        Policy policy = Policy.of(request.getRequestURI());
        // 现有策略都只针对写操作：GET /analysis-sessions/{id}/messages 是读历史，
        // 如果也按 POST 计入日配额，翻一次历史就烧掉一轮追问额度。
        if (policy == null || !"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String identity = identity(request);
        RateLimitService.Decision decision = rateLimitService.tryAcquire(
                "tb:" + policy.name + ":" + identity, policy.capacity, policy.ratePerSecond);
        if (!decision.allowed()) {
            writeTooManyRequests(response, "请求过于频繁，请稍后再试", decision.retryAfterMillis());
            return false;
        }

        if (policy.dailyLimit > 0
                && !rateLimitService.consumeDaily(
                        "quota:" + policy.name + ":" + identity + ":" + LocalDate.now(), policy.dailyLimit)) {
            writeTooManyRequests(response, "今日额度已用完，请明天再试", -1);
            return false;
        }
        return true;
    }

    private String identity(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        return userId != null ? "u" + userId : "ip" + ClientIp.of(request);
    }

    private void writeTooManyRequests(HttpServletResponse response, String message, long retryAfterMillis)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (retryAfterMillis > 0) {
            response.setHeader("Retry-After", String.valueOf(Math.max(1, retryAfterMillis / 1000)));
        }
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(429, message)));
    }
}

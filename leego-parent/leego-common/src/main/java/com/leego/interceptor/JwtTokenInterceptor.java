package com.leego.interceptor;

import com.leego.properties.JwtProperties;
import com.leego.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

@Component
public class JwtTokenInterceptor implements HandlerInterceptor {

    /** 允许匿名、但带了 token 仍要识别用户的路径。 */
    private static final Set<String> OPTIONAL_AUTH_PATHS = Set.of("/api/v1/product/search");

    @Autowired
    private JwtProperties jwtProperties;

    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String token = request.getHeader(jwtProperties.getTokenName());
        
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        boolean anonymous = token == null || token.isBlank();

        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getSecretKey(), token);
            request.setAttribute("userId", Long.valueOf(claims.get("userId").toString()));
            request.setAttribute("username", claims.get("username"));
            return true;
        } catch (Exception ex) {
            // 只有「没带 token」的游客才放行；带了但解析失败说明 token 过期或被篡改，
            // 这种情况要返回 401 让前端刷新，否则会被静默降级成游客。
            if (anonymous && OPTIONAL_AUTH_PATHS.contains(request.getRequestURI())) {
                return true;
            }
            response.setStatus(401);
            return false;
        }
    }
}

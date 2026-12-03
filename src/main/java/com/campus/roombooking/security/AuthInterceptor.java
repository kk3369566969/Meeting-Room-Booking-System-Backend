package com.campus.roombooking.security;

import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录拦截器：从 {@code Authorization: Bearer <token>} 解析会话，写入 {@link UserContext}。
 *
 * <p>令牌无效或过期统一返回 401，让小程序端触发重新登录。身份不来自任何请求参数。</p>
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final SessionService sessionService;

    public AuthInterceptor(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith(BEARER_PREFIX) ? header.substring(BEARER_PREFIX.length()) : "";
        String userId = sessionService.resolve(token);
        if (userId == null) {
            throw BizException.unauthenticated("登录已失效，请重新登录");
        }
        UserContext.set(userId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 线程复用，必须清理，否则会串到下一个请求
        UserContext.clear();
    }
}

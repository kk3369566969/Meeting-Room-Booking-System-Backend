package com.campus.roombooking.config;

import com.campus.roombooking.security.AuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层装配：统一给 /api 与 /api/** 挂登录拦截器。
 *
 * <p>白名单只放健康检查与登录接口，其余接口一律要求有效会话。
 * {@code /api} 本身是给老前端保留的 action 分发入口，同样需要登录。</p>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    public WebMvcConfig(AuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api", "/api/**")
                .excludePathPatterns("/api/health", "/api/auth/login", "/health", "/dev/login");
    }
}

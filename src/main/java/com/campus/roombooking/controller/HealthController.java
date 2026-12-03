package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.config.BookingProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查。小程序联调时先用它确认服务已启动、连的是哪个库。
 */
@RestController
public class HealthController {

    private final BookingProperties properties;

    public HealthController(BookingProperties properties) {
        this.properties = properties;
    }

    /**
     * 服务健康状态。
     *
     * <p>返回运行模式、数据库类型与开发登录开关，不返回任何连接串或凭据。</p>
     */
    @GetMapping({"/api/health", "/health"})
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("mode", "local-development");
        body.put("database", "mysql");
        body.put("devLogin", properties.isDevLogin());
        return ApiResponse.ok(body);
    }
}

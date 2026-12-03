package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.vo.DashboardVO;
import com.campus.roombooking.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 负责人看板。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private final DashboardService dashboardService;

    public AdminDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    /**
     * 待办统计。
     *
     * <p>返回待确认预约、待审核身份、待处理反馈、生效中的使用限制数量以及预约总数。
     * 仅独立授权的办公室负责人可访问。</p>
     */
    @GetMapping("/dashboard")
    public ApiResponse<DashboardVO> dashboard() {
        return ApiResponse.ok(dashboardService.stats(UserContext.requireUserId()));
    }
}

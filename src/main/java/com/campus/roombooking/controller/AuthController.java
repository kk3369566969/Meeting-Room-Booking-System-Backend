package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.LoginDTO;
import com.campus.roombooking.vo.LoginVO;
import com.campus.roombooking.vo.MeVO;
import com.campus.roombooking.service.AuthService;
import com.campus.roombooking.service.MeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证：登录、登出、取当前用户聚合信息。
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final MeService meService;

    public AuthController(AuthService authService, MeService meService) {
        this.authService = authService;
        this.meService = meService;
    }

    /**
     * 本地开发登录。
     *
     * <p>入参 account（必填）+ password（可选，传了就校验）；成功后返回 12 小时有效的令牌，
     * 后续请求放在 {@code Authorization: Bearer <token>} 里。</p>
     *
     * <p>{@code /dev/login} 是给老版小程序保留的别名，行为完全一致。</p>
     */
    @PostMapping({"/api/auth/login", "/dev/login"})
    public ApiResponse<LoginVO> login(@RequestBody LoginDTO request) {
        return ApiResponse.ok(authService.devLogin(request));
    }

    /**
     * 退出登录：删除当前令牌，之后的请求都会返回 401。
     */
    @PostMapping("/api/auth/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        authService.logout(token);
        return ApiResponse.ok();
    }

    /**
     * 当前用户聚合信息。
     *
     * <p>返回本人资料（含 isAdmin）、身份审核历史、服务器时间、可预约窗口、
     * 生效中的使用限制，以及首页提醒（各日期预约数 + 未读通知数）。</p>
     */
    @GetMapping("/api/auth/me")
    public ApiResponse<MeVO> me() {
        return ApiResponse.ok(meService.me(UserContext.requireUserId()));
    }
}

package com.campus.roombooking.service.impl;

import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.dto.LoginDTO;
import com.campus.roombooking.vo.LoginVO;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.service.AuthService;
import com.campus.roombooking.service.SessionService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 本地开发登录实现。
 * 账号以数据库里的初始数据为准，不维护第二份静态账号列表。
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    private static final String MODE_TEXT = "本地开发 · 虚构测试身份";

    private final UserDirectoryService userDirectoryService;
    private final SessionService sessionService;
    private final BookingProperties properties;

    public AuthServiceImpl(UserDirectoryService userDirectoryService, SessionService sessionService, BookingProperties properties) {
        this.userDirectoryService = userDirectoryService;
        this.sessionService = sessionService;
        this.properties = properties;
    }

    @Override
    public LoginVO devLogin(LoginDTO request) {
        if (!properties.isDevLogin()) {
            log.warn("开发登录已关闭，拒绝登录请求");
            throw BizException.forbidden("开发登录已关闭");
        }
        String account = request == null ? null : request.getAccount();
        if (account == null || account.isBlank()) {
            throw BizException.validation("请输入测试账号");
        }
        User user = userDirectoryService.find(account.trim());
        if (user == null) {
            log.warn("登录失败：账号不存在 account={}", account.trim());
            throw BizException.validation("测试账号不存在，请先初始化数据库并写入初始数据");
        }
        // 密码可选：演示环境允许只选账号进入；传了就必须对。
        if (request.getPassword() != null && !request.getPassword().equals(user.getPassword())) {
            // 只记账号，绝不记密码
            log.warn("登录失败：密码不正确 account={} userId={}", account.trim(), user.getId());
            throw BizException.unauthenticated("账号或密码不正确");
        }
        String token = sessionService.issue(user.getId());
        log.info("登录成功 userId={} identityType={} verification={} admin={}",
                user.getId(), user.getIdentityType(), user.getVerification(),
                userDirectoryService.isAdmin(user.getId()));
        return new LoginVO(token, MODE_TEXT, "mysql");
    }

    @Override
    public void logout(String token) {
        sessionService.revoke(token);
        log.info("退出登录，会话已吊销");
    }
}

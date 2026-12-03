package com.campus.roombooking.service;

import com.campus.roombooking.dto.LoginDTO;
import com.campus.roombooking.vo.LoginVO;

/**
 * 本地开发登录。
 *
 * <p>生产环境由微信可信上下文取身份，不暴露账号密码登录入口。</p>
 */
public interface AuthService {

    /** 账号密码登录，返回随机会话令牌。 */
    LoginVO devLogin(LoginDTO request);

    /** 主动登出，删除会话。 */
    void logout(String token);
}

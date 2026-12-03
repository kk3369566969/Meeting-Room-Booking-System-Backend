package com.campus.roombooking.service;

/**
 * 会话令牌管理：签发、校验、撤销。
 * 库里只存摘要，令牌原文只在签发时返回一次。
 */
public interface SessionService {

    /** 签发 12 小时有效的令牌。 */
    String issue(String userId);

    /** 令牌 → 用户 ID；无效或过期返回 null。 */
    String resolve(String token);

    /** 撤销令牌（登出）。 */
    void revoke(String token);
}

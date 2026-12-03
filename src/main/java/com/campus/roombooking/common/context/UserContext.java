package com.campus.roombooking.common.context;

/**
 * 当前登录用户上下文。
 *
 * <p>身份只来自 {@code Authorization: Bearer <token>} 解析出的会话，任何接口都不接收
 * 客户端传入的 userId 作为归属依据，避免越权。</p>
 */
public final class UserContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(String userId) {
        CURRENT.set(userId);
    }

    /** 取当前用户；未登录时直接抛出 401，controller 不需要判空。 */
    public static String requireUserId() {
        String userId = CURRENT.get();
        if (userId == null) {
            throw com.campus.roombooking.common.exception.BizException.unauthenticated("请先登录");
        }
        return userId;
    }

    public static String userIdOrNull() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}

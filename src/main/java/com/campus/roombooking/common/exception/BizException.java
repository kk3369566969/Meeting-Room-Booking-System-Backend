package com.campus.roombooking.common.exception;

import lombok.Getter;

/**
 * 业务异常：所有可预期的失败都以它抛出，由 {@link GlobalExceptionHandler} 统一转成
 * {@code {ok:false,error:{code,message}}} 与对应的 HTTP 状态码。
 *
 * <p>code 是给前端做分支的稳定标识，message 是给用户看的中文提示，二者都不允许出现技术细节。</p>
 */
@Getter
public class BizException extends RuntimeException {

    private final String code;
    private final int status;

    public BizException(String code, String message, int status) {
        super(message);
        this.code = code;
        this.status = status;
    }

    /* ---------------- 通用 ---------------- */

    public static BizException validation(String message) {
        return new BizException("VALIDATION", message, 400);
    }

    public static BizException unauthenticated(String message) {
        return new BizException("UNAUTHENTICATED", message, 401);
    }

    public static BizException forbidden(String message) {
        return new BizException("FORBIDDEN", message, 403);
    }

    public static BizException notFound(String message) {
        return new BizException("NOT_FOUND", message, 404);
    }

    public static BizException conflict(String message) {
        return new BizException("CONFLICT", message, 409);
    }

    public static BizException state(String message) {
        return new BizException("STATE", message, 409);
    }

    /* ---------------- 预约域 ---------------- */

    public static BizException identityRequired(String message) {
        return new BizException("IDENTITY_REQUIRED", message, 403);
    }

    public static BizException identityConflict(String message) {
        return new BizException("IDENTITY_CONFLICT", message, 409);
    }

    public static BizException restricted(String message) {
        return new BizException("RESTRICTED", message, 403);
    }

    public static BizException timeRange(String message) {
        return new BizException("TIME_RANGE", message, 400);
    }

    public static BizException pastTime(String message) {
        return new BizException("PAST_TIME", message, 400);
    }

    public static BizException bookingWindow(String message) {
        return new BizException("BOOKING_WINDOW", message, 400);
    }

    public static BizException capacity(String message) {
        return new BizException("CAPACITY", message, 409);
    }

    public static BizException cancellationCutoff(String message) {
        return new BizException("CANCELLATION_CUTOFF", message, 409);
    }

    public static BizException roomUnavailable(String message) {
        return new BizException("ROOM_UNAVAILABLE", message, 409);
    }

    public static BizException roomInUse(String message) {
        return new BizException("ROOM_IN_USE", message, 409);
    }

    public static BizException idempotencyMismatch(String message) {
        return new BizException("IDEMPOTENCY_MISMATCH", message, 409);
    }

    public static BizException previewChanged(String message) {
        return new BizException("PREVIEW_CHANGED", message, 409);
    }

    /* ---------------- 签到域 ---------------- */

    /** 不在「开始 ~ 开始+15 分钟」的签到窗口内。 */
    public static BizException checkinWindow(String message) {
        return new BizException("CHECKIN_WINDOW", message, 409);
    }

    /** 定位超出会议室允许范围。 */
    public static BizException checkinDistance(String message) {
        return new BizException("CHECKIN_DISTANCE", message, 409);
    }

    /** 已经签到过，或并发请求已被另一请求抢先。 */
    public static BizException checkinDone(String message) {
        return new BizException("CHECKIN_DONE", message, 409);
    }

    /* ---------------- 上传 ---------------- */

    public static BizException avatarSize(String message) {
        return new BizException("AVATAR_SIZE", message, 413);
    }

    public static BizException photoSize(String message) {
        return new BizException("PHOTO_SIZE", message, 413);
    }
}

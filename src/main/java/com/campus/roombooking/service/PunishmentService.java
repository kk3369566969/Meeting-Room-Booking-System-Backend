package com.campus.roombooking.service;

import com.campus.roombooking.vo.PunishmentVO;
import com.campus.roombooking.entity.Punishment;

/**
 * 使用限制（违规暂停预约权限）。
 * 是否生效由 status=active 且 end_at 未到推算，status 只表达是否被提前解除。
 */
public interface PunishmentService {

    /** 当前生效中的限制；没有则返回 null。 */
    Punishment activeOf(String userId, long now);

    /** 实体 → 视图（补充 active / statusText / remainingDays）。 */
    PunishmentVO view(Punishment punishment, long now);

    /** 对指定用户施加限制（7—180 天），已有生效限制时拒绝。 */
    PunishmentVO punish(String adminId, String userId, Integer days, String reason);

    /** 提前解除限制。 */
    PunishmentVO release(String adminId, String id, String reason);

    /** 生效中的限制总数（看板用）。 */
    long activeCount(long now);
}

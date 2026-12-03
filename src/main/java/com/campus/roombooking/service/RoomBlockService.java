package com.campus.roombooking.service;

import com.campus.roombooking.dto.RoomBlockDTO;
import com.campus.roombooking.vo.RoomBlockPreviewVO;
import com.campus.roombooking.vo.RoomBlockVO;

/**
 * 会议室停用：预览受影响预约 → 按预览版本创建 → 提前解除。
 *
 * <p>创建停用会在同一事务里取消区间内的有效预约并逐条通知，
 * 因此必须先预览拿版本号，避免「刚提交就有人预约」导致漏通知。</p>
 */
public interface RoomBlockService {

    /** 预览：列出会被取消的预约并返回 previewVersion。 */
    RoomBlockPreviewVO preview(String adminId, RoomBlockDTO request);

    /** 创建停用（幂等：同一 requestId 重放返回原记录）。 */
    RoomBlockVO create(String adminId, RoomBlockDTO request);

    /** 提前解除停用；已取消的预约不会自动恢复。 */
    RoomBlockVO release(String adminId, String id, String reason);
}

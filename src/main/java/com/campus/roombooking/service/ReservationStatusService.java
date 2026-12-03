package com.campus.roombooking.service;

/**
 * 时间驱动的预约状态落库。
 *
 * <p>pending 过了开始时间即「已失效」，approved 过了结束时间即「已完成」。
 * 读取路径上顺手落库并补发失效通知，避免为这件事单独跑定时任务。</p>
 */
public interface ReservationStatusService {

    /**
     * 把到点的预约状态写回库。
     *
     * @param now    当前时间戳
     * @param roomId 只处理该房间；null 表示不限制
     * @param userId 只处理该用户；null 表示不限制
     */
    void sync(long now, String roomId, String userId);
}

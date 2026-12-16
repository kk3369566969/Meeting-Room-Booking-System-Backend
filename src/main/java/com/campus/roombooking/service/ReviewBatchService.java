package com.campus.roombooking.service;

import com.campus.roombooking.entity.ReviewBatch;

import java.util.List;

/**
 * 自动审核批次服务（设计说明 §2、§6.4）。
 */
public interface ReviewBatchService {

    /**
     * 执行指定截止时刻的批次；批次号由截止时刻唯一决定，重复调用幂等（已成功/处理中的批次直接返回既有记录）。
     *
     * @param deadlineAt 批次截止时刻（毫秒，整 15 分边界）；只处理该时刻前入库的待自动审核申请
     */
    ReviewBatch runBatch(long deadlineAt);

    /**
     * 管理员手动触发（测试/运维）：deadlineAt 为空时取当前 15 分钟槽的起点，否则取其值。
     */
    ReviewBatch triggerByAdmin(String adminId, Long deadlineAt);

    List<ReviewBatch> recent(String adminId, int limit);
}

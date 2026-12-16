package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 自动审核批次记录：一行 = 一个 15 分钟批次，主键即批次号（如 b202612161430）。
 *
 * <p>唯一主键天然防多实例 / 重复触发重复执行同一批次。</p>
 */
@Data
@TableName("review_batches")
public class ReviewBatch {

    @TableId(type = IdType.INPUT)
    private String id;
    /** 批次截止时刻：只处理该时刻前已入库的待自动审核申请。 */
    private Long deadlineAt;
    private Long startedAt;
    private Long finishedAt;
    /** running / success / partial / failed */
    private String status;
    /** 求解器状态说明（如 OR_TOOLS:OPTIMAL / BACKTRACKING）。 */
    private String solverStatus;
    private Integer assignedCount;
    private Integer totalCount;
    private String failReason;
    private Integer retryCount;
}

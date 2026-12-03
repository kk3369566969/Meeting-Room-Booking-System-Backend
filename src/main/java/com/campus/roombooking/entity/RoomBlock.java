package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/**
 * 会议室停用表 room_blocks。
 * 创建停用时会把区间内有效预约一并取消，cancelledCount 保留当时影响的数量。
 */
@Data
@TableName("room_blocks")
public class RoomBlock {

    @TableId(type = IdType.INPUT)
    private String id;

    private String roomId;

    private LocalDate startDate;

    private LocalDate endDate;

    private String startTime;

    private String endTime;

    private Long startAt;

    private Long endAt;

    private String reason;

    /** 创建请求标识，用于幂等。 */
    private String requestId;

    private String fingerprint;

    /** active / released。到期由 end_at 推算，status 只表达是否被提前解除。 */
    private String status;

    private String createdBy;

    private Long createdAt;

    private Integer cancelledCount;

    private Long releasedAt;

    private String releasedBy;

    private String releaseReason;
}

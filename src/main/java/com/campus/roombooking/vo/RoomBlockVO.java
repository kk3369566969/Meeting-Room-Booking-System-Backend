package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 会议室停用记录视图（管理员）。
 */
@Data
public class RoomBlockVO {

    private String id;
    private String roomId;
    private String startDate;
    private String endDate;
    private String start;
    private String end;
    private Long startAt;
    private Long endAt;
    private String reason;
    private String status;
    private String createdBy;
    private Long createdAt;
    private Integer cancelledCount;
    private Long releasedAt;
    private String releasedBy;
    private String releaseReason;

    private String createdByName;
    private String releasedByName;
    /** 当前是否仍可解除。 */
    private boolean canRelease;
    /** 已解除 / 已结束 / 已安排 / 停用中。 */
    private String statusText;
    /** 幂等重放标记，首次创建时不返回。 */
    private Boolean replayed;
}

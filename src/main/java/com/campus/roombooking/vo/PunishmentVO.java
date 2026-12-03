package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 使用限制视图。
 * active 由 status=active 且未到期推算；remainingDays 为剩余自然日（不足一天按 1 天计）。
 */
@Data
public class PunishmentVO {

    private String id;
    private String userId;
    private String reason;
    private Integer days;
    private Long startAt;
    private Long endAt;
    private String status;
    private String createdBy;
    private Long createdAt;
    private Long releasedAt;
    private String releasedBy;
    private String releaseReason;

    private boolean active;
    private String startDate;
    private String endDate;
    /** 限制中 / 已解除 / 已到期。 */
    private String statusText;
    private int remainingDays;
}

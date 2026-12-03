package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 使用限制表 punishments：违规用户在一段时间内不能新建预约。
 * 是否生效由 end_at 与 status 共同决定（status=active 且未到期）。
 */
@Data
@TableName("punishments")
public class Punishment {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    private String reason;

    /** 限制天数，7—180。 */
    private Integer days;

    private Long startAt;

    private Long endAt;

    /** active / released。 */
    private String status;

    private String createdBy;

    private Long createdAt;

    private Long releasedAt;

    private String releasedBy;

    private String releaseReason;
}

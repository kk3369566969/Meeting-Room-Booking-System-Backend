package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 站内通知表 notifications。
 * 审核结果、到点失效、管理员/停用取消、处罚与解除都会写一条，随业务事务一起提交。
 */
@Data
@TableName("notifications")
public class Notification {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    /** 关联预约；处罚类通知为空。 */
    private String reservationId;

    /** reservation-approved / reservation-rejected / reservation-expired / admin-cancelled / room-block-cancelled / punishment-created / punishment-released。 */
    private String type;

    private String content;

    private Long createdAt;

    private Long readAt;
}

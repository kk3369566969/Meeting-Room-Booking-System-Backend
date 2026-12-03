package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 站内通知视图。
 */
@Data
public class NotificationVO {

    private String id;
    private String userId;
    private String reservationId;
    private String type;
    private String content;
    private Long createdAt;
    private Long readAt;
}

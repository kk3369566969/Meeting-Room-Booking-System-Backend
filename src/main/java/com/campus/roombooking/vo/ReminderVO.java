package com.campus.roombooking.vo;

import lombok.Data;

import java.util.Map;

/**
 * 首页提醒：本人在每个日期的有效预约数量，以及未读通知数。
 */
@Data
public class ReminderVO {

    /** 日期(yyyy-MM-dd) → 待确认/成功记录数。 */
    private Map<String, Integer> bookingDates;
    private long unreadCount;
}

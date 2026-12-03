package com.campus.roombooking.vo;

import lombok.Data;

import java.util.List;

/**
 * 「我的」聚合视图：一次请求返回首页/个人中心需要的全部信息。
 */
@Data
public class MeVO {

    private UserVO user;
    private List<IdentityVO> identityHistory;
    private long serverNow;
    private BookingWindowVO bookingWindow;
    /** 生效中的使用限制；无则为 null。 */
    private PunishmentVO restriction;
    private ReminderVO reminders;
}

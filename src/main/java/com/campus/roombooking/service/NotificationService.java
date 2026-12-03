package com.campus.roombooking.service;

import com.campus.roombooking.vo.NotificationVO;

import java.util.List;

/**
 * 站内通知：随业务事务一起写入，不做异步投递，保证「审核成功」与「收到通知」同生共死。
 */
public interface NotificationService {

    /** 写一条通知（供其它 service 在事务内调用）。 */
    void push(String userId, String reservationId, String type, String content, long now);

    /** 本人通知列表，按时间倒序。 */
    List<NotificationVO> mine(String userId);

    /** 标记单条已读；只能操作本人的通知。 */
    NotificationVO read(String userId, String id);

    /** 把某条预约下所有未读通知标记已读，返回本次标记数。 */
    int readByReservation(String userId, String reservationId);

    /** 未读数量。 */
    long unreadCount(String userId);
}

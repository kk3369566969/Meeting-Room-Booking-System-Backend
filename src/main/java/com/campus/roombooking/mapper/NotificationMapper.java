package com.campus.roombooking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.roombooking.entity.Notification;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 站内通知表数据访问。
 */
public interface NotificationMapper extends BaseMapper<Notification> {

    /** 把某条预约下本人所有未读通知批量标记已读，返回影响条数。 */
    @Update("""
            UPDATE notifications SET read_at = #{now}
            WHERE user_id = #{userId} AND reservation_id = #{reservationId} AND read_at IS NULL
            """)
    int markReservationRead(@Param("userId") String userId,
                            @Param("reservationId") String reservationId,
                            @Param("now") long now);
}

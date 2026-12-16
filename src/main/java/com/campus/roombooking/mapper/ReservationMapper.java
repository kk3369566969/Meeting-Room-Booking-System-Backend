package com.campus.roombooking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.roombooking.entity.Reservation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 预约表数据访问。
 */
public interface ReservationMapper extends BaseMapper<Reservation> {

    /**
     * 原子插入：把「同房间、同时段未冲突」的判定下推到数据库。
     *
     * <p>先查后插在并发下会出现重复预约（两个事务都读到空档）。这里用
     * {@code INSERT ... SELECT ... WHERE NOT EXISTS}，由 InnoDB 在
     * reservations_room_day 索引上加的间隙锁在提交点完成互斥；
     * 返回 0 表示该时段已被占用。</p>
     *
     * <p>2026-12-16 起只有已确认（approved）视为占用：学生待自动审核/待人工审核
     * 申请不锁房、可重叠共存；本方法用于教师直接预约、批次落地前的原子确认路径。</p>
     */
    @Insert("""
            INSERT INTO reservations (id, user_id, room_id, date_value, start_time, end_time, start_at, end_at,
                responsible_teacher, borrower_name, purpose, attendees, phone, notes,
                applicant_name, student_no, identity_type, status, created_at)
            SELECT #{r.id}, #{r.userId}, #{r.roomId}, #{r.dateValue}, #{r.startTime}, #{r.endTime}, #{r.startAt}, #{r.endAt},
                #{r.responsibleTeacher}, #{r.borrowerName}, #{r.purpose}, #{r.attendees}, #{r.phone}, #{r.notes},
                #{r.applicantName}, #{r.studentNo}, #{r.identityType}, #{r.status}, #{r.createdAt}
            FROM DUAL
            WHERE NOT EXISTS (
                SELECT 1 FROM reservations FORCE INDEX (reservations_room_day)
                WHERE room_id = #{r.roomId}
                  AND date_value = #{r.dateValue}
                  AND status = 'approved' 
                  AND start_at < #{r.endAt}
                  AND end_at > #{r.startAt})
              AND NOT EXISTS (
                SELECT 1 FROM room_blocks FORCE INDEX (room_blocks_room)
                WHERE room_id = #{r.roomId}
                  AND status = 'active'
                  AND start_at < #{r.endAt}
                  AND end_at > #{r.startAt})
            """)
    int insertIfNoConflict(@Param("r") Reservation reservation);
}

package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.ReservationStatusService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 时间驱动状态落库实现。
 *
 * <p>只处理「状态还没变」的行：第一次读到时落库并通知，之后的请求自然命中 0 行，
 * 不会重复推送「已失效」。</p>
 */
@Slf4j
@Service
public class ReservationStatusServiceImpl implements ReservationStatusService {

    private final ReservationMapper reservationMapper;
    private final NotificationService notificationService;

    public ReservationStatusServiceImpl(ReservationMapper reservationMapper, NotificationService notificationService) {
        this.reservationMapper = reservationMapper;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sync(long now, String roomId, String userId) {
        // 待确认且已过开始时间 → 已失效
        LambdaQueryWrapper<Reservation> expired = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "pending")
                .le(Reservation::getStartAt, now)
                .eq(roomId != null, Reservation::getRoomId, roomId)
                .eq(userId != null, Reservation::getUserId, userId);
        for (Reservation row : reservationMapper.selectList(expired)) {
            row.setStatus("expired");
            row.setStateChangedAt(now);
            reservationMapper.updateById(row);
            notificationService.push(row.getUserId(), row.getId(), "reservation-expired",
                    row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请因开始时仍未审核已失效。", now);
            log.info("预约自动失效 id={} userId={} roomId={} 开始时间={} {}",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getStartTime());
        }

        // 已通过且已过结束时间 → 已完成
        LambdaQueryWrapper<Reservation> completed = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "approved")
                .le(Reservation::getEndAt, now)
                .eq(roomId != null, Reservation::getRoomId, roomId)
                .eq(userId != null, Reservation::getUserId, userId);
        List<Reservation> finished = reservationMapper.selectList(completed);
        for (Reservation row : finished) {
            row.setStatus("completed");
            row.setStateChangedAt(now);
            reservationMapper.updateById(row);
            log.info("预约自动完成 id={} userId={} roomId={} 结束时间={} {}",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getEndTime());
        }
    }
}

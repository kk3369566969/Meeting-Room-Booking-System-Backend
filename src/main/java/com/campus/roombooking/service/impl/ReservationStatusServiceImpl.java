package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.config.BookingProperties;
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
 *
 * <p>三段判定的先后顺序不能调换：先判「未签到释放」再判「已完成」，
 * 否则开始后一直没人签到的预约会先被标成 completed，永远释放不了时段。</p>
 */
@Slf4j
@Service
public class ReservationStatusServiceImpl implements ReservationStatusService {

    private final ReservationMapper reservationMapper;
    private final NotificationService notificationService;
    private final BookingProperties properties;

    public ReservationStatusServiceImpl(ReservationMapper reservationMapper,
                                       NotificationService notificationService,
                                       BookingProperties properties) {
        this.reservationMapper = reservationMapper;
        this.notificationService = notificationService;
        this.properties = properties;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sync(long now, String roomId, String userId) {
        // 1. 待确认且已过开始时间 → 已失效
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

        // 1.5 自动审核批次未及时分配：已到开始时间仍待自动审核 → 未能及时分配
        LambdaQueryWrapper<Reservation> autoMissed = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "auto_pending")
                .le(Reservation::getStartAt, now)
                .eq(roomId != null, Reservation::getRoomId, roomId)
                .eq(userId != null, Reservation::getUserId, userId);
        for (Reservation row : reservationMapper.selectList(autoMissed)) {
            row.setStatus("timely_missed");
            row.setFailReason("未能在开始前完成自动审核批次处理");
            row.setStateChangedAt(now);
            reservationMapper.update(row, Wrappers.<Reservation>lambdaUpdate()
                    .eq(Reservation::getId, row.getId())
                    .eq(Reservation::getStatus, "auto_pending"));
            notificationService.push(row.getUserId(), row.getId(), "reservation-timely-missed",
                    row.getRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请未能在开始前完成自动审核，未能确认。请重新选择时间申请或联系管理员。", now);
            log.info("自动审核未能及时分配 id={} userId={} roomId={} 开始时间={} {}",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getStartTime());
        }

        // 1.6 待人工审核超过截止（开始前 30 分钟）→ 未能及时审核
        long cutoff = properties.manualReviewCutoffMillis();
        LambdaQueryWrapper<Reservation> manualMissed = Wrappers.<Reservation>lambdaQuery()
                .in(Reservation::getStatus, "manual_pending", "pending")
                .le(Reservation::getStartAt, now + cutoff)
                .eq(roomId != null, Reservation::getRoomId, roomId)
                .eq(userId != null, Reservation::getUserId, userId);
        for (Reservation row : reservationMapper.selectList(manualMissed)) {
            row.setStatus("timely_missed");
            row.setFailReason("人工审核未在截止前完成");
            row.setStateChangedAt(now);
            int updated = reservationMapper.update(row, Wrappers.<Reservation>lambdaUpdate()
                    .eq(Reservation::getId, row.getId())
                    .in(Reservation::getStatus, "manual_pending", "pending"));
            if (updated == 0) {
                continue;
            }
            notificationService.push(row.getUserId(), row.getId(), "reservation-timely-missed",
                    row.getRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请未能在开始前 " + properties.getPolicy().getManualReviewCutoffMinutes()
                            + " 分钟完成人工审核，未能确认。请重新选择时间申请或联系管理员。", now);
            log.info("人工审核超时未处理 id={} userId={} roomId={} 开始时间={} {}",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getStartTime());
        }

        // 2. 已通过、未签到、且已过签到窗口 → 未签到释放（时段让给他人）
        //    必须排在 completed 之前：否则会议结束得早的未签到预约会先被标成「已完成」。
        long window = properties.checkinWindowMillis();
        LambdaQueryWrapper<Reservation> noShow = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "approved")
                .isNull(Reservation::getCheckinAt)
                .le(Reservation::getStartAt, now - window)
                .eq(roomId != null, Reservation::getRoomId, roomId)
                .eq(userId != null, Reservation::getUserId, userId);
        for (Reservation row : reservationMapper.selectList(noShow)) {
            row.setStatus("no_show");
            row.setStateChangedAt(now);
            reservationMapper.updateById(row);
            notificationService.push(row.getUserId(), row.getId(), "reservation-no-show",
                    row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 因开始后 " + properties.getPolicy().getCheckinWindowMinutes()
                            + " 分钟内未签到，已释放该时段，其他人可以预约。", now);
            log.info("预约未签到释放 id={} userId={} roomId={} 开始时间={} {} 窗口={}分钟",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getStartTime(),
                    properties.getPolicy().getCheckinWindowMinutes());
        }

        // 3. 已通过且已过结束时间 → 已完成（已签到或免签到的历史记录）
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
            log.info("预约自动完成 id={} userId={} roomId={} 结束时间={} {} 已签到={}",
                    row.getId(), row.getUserId(), row.getRoomId(), row.getDateValue(), row.getEndTime(),
                    row.getCheckinAt() != null);
        }
    }
}

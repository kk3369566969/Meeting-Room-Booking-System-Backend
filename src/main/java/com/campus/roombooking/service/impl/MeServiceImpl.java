package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.vo.MeVO;
import com.campus.roombooking.vo.ReminderVO;
import com.campus.roombooking.entity.Punishment;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.service.IdentityService;
import com.campus.roombooking.service.MeService;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.ReservationStatusService;
import com.campus.roombooking.service.UserDirectoryService;
import com.campus.roombooking.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「我的」聚合实现。
 *
 * <p>先按当前时间把本人到点的预约状态落库（并补发失效通知），再统计提醒，
 * 这样首页看到的待办数和列表内容始终一致。</p>
 */
@Service
public class MeServiceImpl implements MeService {

    private final UserDirectoryService userDirectoryService;
    private final UserService userService;
    private final IdentityService identityService;
    private final PunishmentService punishmentService;
    private final ReservationStatusService reservationStatusService;
    private final NotificationService notificationService;
    private final ReservationMapper reservationMapper;
    private final BookingProperties properties;

    public MeServiceImpl(UserDirectoryService userDirectoryService,
                         UserService userService,
                         IdentityService identityService,
                         PunishmentService punishmentService,
                         ReservationStatusService reservationStatusService,
                         NotificationService notificationService,
                         ReservationMapper reservationMapper,
                         BookingProperties properties) {
        this.userDirectoryService = userDirectoryService;
        this.userService = userService;
        this.identityService = identityService;
        this.punishmentService = punishmentService;
        this.reservationStatusService = reservationStatusService;
        this.notificationService = notificationService;
        this.reservationMapper = reservationMapper;
        this.properties = properties;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MeVO me(String userId) {
        long now = TimeUtils.now();
        User user = userDirectoryService.require(userId);
        reservationStatusService.sync(now, null, userId);

        Map<String, Integer> bookingDates = new LinkedHashMap<>();
        LambdaQueryWrapper<Reservation> query = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getUserId, userId)
                .in(Reservation::getStatus, "pending", "approved");
        for (Reservation row : reservationMapper.selectList(query)) {
            boolean live = ("pending".equals(row.getStatus()) && row.getStartAt() > now)
                    || ("approved".equals(row.getStatus()) && row.getEndAt() > now);
            if (live) {
                bookingDates.merge(row.getDateValue().toString(), 1, Integer::sum);
            }
        }

        ReminderVO reminders = new ReminderVO();
        reminders.setBookingDates(bookingDates);
        reminders.setUnreadCount(notificationService.unreadCount(userId));

        Punishment restriction = punishmentService.activeOf(userId, now);

        MeVO view = new MeVO();
        view.setUser(userService.toVO(user));
        view.setIdentityHistory(identityService.historyOf(userId));
        view.setServerNow(now);
        view.setBookingWindow(properties.window(now));
        view.setRestriction(restriction == null ? null : punishmentService.view(restriction, now));
        view.setReminders(reminders);
        return view;
    }
}

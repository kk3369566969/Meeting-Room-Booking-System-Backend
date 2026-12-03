package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.vo.DashboardVO;
import com.campus.roombooking.entity.Feedback;
import com.campus.roombooking.entity.IdentityReview;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.mapper.FeedbackMapper;
import com.campus.roombooking.mapper.IdentityReviewMapper;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.service.DashboardService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.UserDirectoryService;
import org.springframework.stereotype.Service;

/**
 * 看板实现：只做计数，不返回任何明细。
 */
@Service
public class DashboardServiceImpl implements DashboardService {

    private final ReservationMapper reservationMapper;
    private final IdentityReviewMapper identityReviewMapper;
    private final FeedbackMapper feedbackMapper;
    private final PunishmentService punishmentService;
    private final UserDirectoryService userDirectoryService;

    public DashboardServiceImpl(ReservationMapper reservationMapper,
                                IdentityReviewMapper identityReviewMapper,
                                FeedbackMapper feedbackMapper,
                                PunishmentService punishmentService,
                                UserDirectoryService userDirectoryService) {
        this.reservationMapper = reservationMapper;
        this.identityReviewMapper = identityReviewMapper;
        this.feedbackMapper = feedbackMapper;
        this.punishmentService = punishmentService;
        this.userDirectoryService = userDirectoryService;
    }

    @Override
    public DashboardVO stats(String adminId) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();

        // 待确认 = 状态 pending 且还没到开始时间，已过期的申请不算待办
        LambdaQueryWrapper<Reservation> pendingReservations = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "pending")
                .gt(Reservation::getStartAt, now);
        long pendingIdentities = count(identityReviewMapper.selectCount(
                Wrappers.<IdentityReview>lambdaQuery().eq(IdentityReview::getStatus, "pending")));
        long pendingFeedback = count(feedbackMapper.selectCount(
                Wrappers.<Feedback>lambdaQuery().eq(Feedback::getStatus, "pending")));

        return new DashboardVO(
                count(reservationMapper.selectCount(pendingReservations)),
                pendingIdentities,
                pendingFeedback,
                punishmentService.activeCount(now),
                count(reservationMapper.selectCount(null)));
    }

    private long count(Long value) {
        return value == null ? 0 : value;
    }
}

package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.vo.NotificationVO;
import com.campus.roombooking.entity.Notification;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.mapper.NotificationMapper;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 站内通知实现。
 */
@Slf4j
@Service
public class NotificationServiceImpl implements NotificationService {

    private final NotificationMapper notificationMapper;
    private final ReservationMapper reservationMapper;

    public NotificationServiceImpl(NotificationMapper notificationMapper, ReservationMapper reservationMapper) {
        this.notificationMapper = notificationMapper;
        this.reservationMapper = reservationMapper;
    }

    @Override
    public void push(String userId, String reservationId, String type, String content, long now) {
        Notification notice = new Notification();
        notice.setId(Ids.uuid());
        notice.setUserId(userId);
        notice.setReservationId(reservationId);
        notice.setType(type);
        notice.setContent(content);
        notice.setCreatedAt(now);
        notificationMapper.insert(notice);
        log.debug("推送站内通知 id={} userId={} 类型={} 关联预约={}",
                notice.getId(), userId, type, reservationId);
    }

    @Override
    public List<NotificationVO> mine(String userId) {
        LambdaQueryWrapper<Notification> query = Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, userId)
                .orderByDesc(Notification::getCreatedAt);
        return notificationMapper.selectList(query).stream().map(this::toVO).toList();
    }

    @Override
    public NotificationVO read(String userId, String id) {
        Notification notice = notificationMapper.selectById(id);
        if (notice == null || !userId.equals(notice.getUserId())) {
            throw BizException.notFound("通知不存在");
        }
        if (notice.getReadAt() == null) {
            notice.setReadAt(TimeUtils.now());
            notificationMapper.updateById(notice);
        }
        return toVO(notice);
    }

    @Override
    public int readByReservation(String userId, String reservationId) {
        Reservation row = reservationMapper.selectById(reservationId);
        if (row == null) {
            throw BizException.notFound("预约不存在");
        }
        if (!userId.equals(row.getUserId())) {
            throw BizException.forbidden("只能阅读本人的预约通知");
        }
        return notificationMapper.markReservationRead(userId, reservationId, TimeUtils.now());
    }

    @Override
    public long unreadCount(String userId) {
        LambdaQueryWrapper<Notification> query = Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, userId)
                .isNull(Notification::getReadAt);
        Long count = notificationMapper.selectCount(query);
        return count == null ? 0 : count;
    }

    private NotificationVO toVO(Notification notice) {
        NotificationVO view = new NotificationVO();
        view.setId(notice.getId());
        view.setUserId(notice.getUserId());
        view.setReservationId(notice.getReservationId());
        view.setType(notice.getType());
        view.setContent(notice.getContent());
        view.setCreatedAt(notice.getCreatedAt());
        view.setReadAt(notice.getReadAt());
        return view;
    }
}

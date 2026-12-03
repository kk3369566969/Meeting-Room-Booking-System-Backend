package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.vo.PunishmentVO;
import com.campus.roombooking.entity.Punishment;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.PunishmentMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 使用限制实现。
 *
 * <p>限制只拦「新建预约」，取消与反馈申诉不拦，否则用户连复议入口都没有。</p>
 */
@Slf4j
@Service
public class PunishmentServiceImpl implements PunishmentService {

    private final PunishmentMapper punishmentMapper;
    private final UserDirectoryService userDirectoryService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final ScopeLockService scopeLockService;
    private final BookingProperties properties;

    public PunishmentServiceImpl(PunishmentMapper punishmentMapper,
                                 UserDirectoryService userDirectoryService,
                                 NotificationService notificationService,
                                 AuditService auditService,
                                 ScopeLockService scopeLockService,
                                 BookingProperties properties) {
        this.punishmentMapper = punishmentMapper;
        this.userDirectoryService = userDirectoryService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.scopeLockService = scopeLockService;
        this.properties = properties;
    }

    @Override
    public Punishment activeOf(String userId, long now) {
        LambdaQueryWrapper<Punishment> query = Wrappers.<Punishment>lambdaQuery()
                .eq(Punishment::getUserId, userId)
                .eq(Punishment::getStatus, "active")
                .gt(Punishment::getEndAt, now)
                .orderByDesc(Punishment::getCreatedAt)
                .last("LIMIT 1");
        return punishmentMapper.selectOne(query);
    }

    @Override
    public PunishmentVO view(Punishment punishment, long now) {
        PunishmentVO view = new PunishmentVO();
        view.setId(punishment.getId());
        view.setUserId(punishment.getUserId());
        view.setReason(punishment.getReason());
        view.setDays(punishment.getDays());
        view.setStartAt(punishment.getStartAt());
        view.setEndAt(punishment.getEndAt());
        view.setStatus(punishment.getStatus());
        view.setCreatedBy(punishment.getCreatedBy());
        view.setCreatedAt(punishment.getCreatedAt());
        view.setReleasedAt(punishment.getReleasedAt());
        view.setReleasedBy(punishment.getReleasedBy());
        view.setReleaseReason(punishment.getReleaseReason());

        boolean active = isLive(punishment, now);
        view.setActive(active);
        view.setStartDate(TimeUtils.dateOf(punishment.getStartAt()));
        view.setEndDate(TimeUtils.dateOf(punishment.getEndAt()));
        view.setStatusText(active ? "限制中" : "released".equals(punishment.getStatus()) ? "已解除" : "已到期");
        view.setRemainingDays(active
                ? (int) Math.max(1, Math.ceil((punishment.getEndAt() - now) / (double) TimeUtils.DAY_MILLIS))
                : 0);
        return view;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PunishmentVO punish(String adminId, String userId, Integer days, String reason) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        User target = userDirectoryService.find(userId);
        if (target == null) {
            throw BizException.notFound("用户不存在");
        }
        if (target.getId().equals(adminId)) {
            throw BizException.validation("不能对自己施加使用限制");
        }
        int min = properties.getPolicy().getPunishment().getMinDays();
        int max = properties.getPolicy().getPunishment().getMaxDays();
        if (days == null || days < min || days > max) {
            throw BizException.validation("限制时长须为 " + min + "—" + max + " 天（"
                    + Math.round(min / 7.0) + " 周至 " + Math.round(max / 30.0) + " 个月）");
        }
        String trimmedReason = Validators.text(reason, "限制原因", 200);

        scopeLockService.lockUser(target.getId());
        Punishment existing = activeOf(target.getId(), now);
        if (existing != null) {
            log.warn("限制创建被拒 userId={} 已有生效限制至 {}", target.getId(), TimeUtils.dateOf(existing.getEndAt()));
            throw BizException.state("该用户已有生效中的限制，到期时间 " + TimeUtils.dateOf(existing.getEndAt())
                    + "，请先解除后再调整");
        }

        Punishment row = new Punishment();
        row.setId(Ids.uuid());
        row.setUserId(target.getId());
        row.setReason(trimmedReason);
        row.setDays(days);
        row.setStartAt(now);
        row.setEndAt(now + (long) days * TimeUtils.DAY_MILLIS);
        row.setStatus("active");
        row.setCreatedBy(adminId);
        row.setCreatedAt(now);
        punishmentMapper.insert(row);

        notificationService.push(target.getId(), null, "punishment-created",
                "因违规记录，你的会议室预约权限暂停 " + days + " 天，至 " + TimeUtils.dateOf(row.getEndAt())
                        + "。原因：" + trimmedReason, now);
        auditService.record(adminId, row.getId(), "punishment.create", trimmedReason + " · " + days + " 天");
        log.info("施加使用限制 id={} userId={} {}天 至={} 操作人={} 原因={}",
                row.getId(), row.getUserId(), days, TimeUtils.dateOf(row.getEndAt()), adminId, trimmedReason);
        return view(row, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PunishmentVO release(String adminId, String id, String reason) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        Punishment row = punishmentMapper.selectById(id);
        if (row == null) {
            throw BizException.notFound("限制记录不存在");
        }
        if (!isLive(row, now)) {
            log.warn("解除限制被拒 限制={} userId={} 状态={}", id, row.getUserId(), row.getStatus());
            throw BizException.state("该限制已到期或已解除，无需重复解除");
        }
        String trimmedReason = Validators.text(reason, "解除原因", 200);

        scopeLockService.lockUser(row.getUserId());
        row.setStatus("released");
        row.setReleasedAt(now);
        row.setReleasedBy(adminId);
        row.setReleaseReason(trimmedReason);
        punishmentMapper.updateById(row);

        notificationService.push(row.getUserId(), null, "punishment-released",
                "你的会议室预约权限限制已由管理员解除，可以正常预约。说明：" + trimmedReason, now);
        auditService.record(adminId, row.getId(), "punishment.release", trimmedReason);
        log.info("解除使用限制 id={} userId={} 操作人={} 原因={}",
                row.getId(), row.getUserId(), adminId, trimmedReason);
        return view(row, now);
    }

    @Override
    public long activeCount(long now) {
        LambdaQueryWrapper<Punishment> query = Wrappers.<Punishment>lambdaQuery()
                .eq(Punishment::getStatus, "active")
                .gt(Punishment::getEndAt, now);
        Long count = punishmentMapper.selectCount(query);
        return count == null ? 0 : count;
    }

    /** 到期由 end_at 推算，status 只表达是否被管理员提前解除。 */
    private boolean isLive(Punishment row, long now) {
        return "active".equals(row.getStatus()) && row.getEndAt() != null && row.getEndAt() > now;
    }
}

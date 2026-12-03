package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Digests;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.dto.RoomBlockDTO;
import com.campus.roombooking.vo.ReservationVO;
import com.campus.roombooking.vo.RoomBlockPreviewVO;
import com.campus.roombooking.vo.RoomBlockVO;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.RoomBlockMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.ReservationService;
import com.campus.roombooking.service.RoomBlockService;
import com.campus.roombooking.service.RoomBlockVOAssembler;
import com.campus.roombooking.service.RoomService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * 会议室停用实现。
 *
 * <p>「先预览、再按版本创建」是为了保证停用与取消通知的一致性：
 * 预览后若有人新预约，版本号变化，提交会被要求重新确认，不会出现漏通知的预约。</p>
 */
@Slf4j
@Service
public class RoomBlockServiceImpl implements RoomBlockService {

    private final RoomBlockMapper roomBlockMapper;
    private final ReservationMapper reservationMapper;
    private final RoomService roomService;
    private final ReservationService reservationService;
    private final NotificationService notificationService;
    private final UserDirectoryService userDirectoryService;
    private final ScopeLockService scopeLockService;
    private final AuditService auditService;
    private final RoomBlockVOAssembler blockVOAssembler;

    public RoomBlockServiceImpl(RoomBlockMapper roomBlockMapper,
                                ReservationMapper reservationMapper,
                                RoomService roomService,
                                ReservationService reservationService,
                                NotificationService notificationService,
                                UserDirectoryService userDirectoryService,
                                ScopeLockService scopeLockService,
                                AuditService auditService,
                                RoomBlockVOAssembler blockVOAssembler) {
        this.roomBlockMapper = roomBlockMapper;
        this.reservationMapper = reservationMapper;
        this.roomService = roomService;
        this.reservationService = reservationService;
        this.notificationService = notificationService;
        this.userDirectoryService = userDirectoryService;
        this.scopeLockService = scopeLockService;
        this.auditService = auditService;
        this.blockVOAssembler = blockVOAssembler;
    }

    @Override
    public RoomBlockPreviewVO preview(String adminId, RoomBlockDTO request) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        Room room = roomService.findRoom(request.getRoomId());
        BlockRange range = blockRange(request, now);
        String reason = Validators.text(request.getReason(), "停用原因", 200);
        String fingerprint = fingerprint(room.getId(), range, reason);

        ensureNoOverlap(room.getId(), range, now);
        List<Reservation> affected = affectedReservations(room.getId(), range, now);
        String previewVersion = previewVersion(fingerprint, affected);

        RoomBlockPreviewVO view = new RoomBlockPreviewVO();
        view.setPreviewVersion(previewVersion);
        view.setRoomId(room.getId());
        view.setStartDate(range.startDate());
        view.setEndDate(range.endDate());
        view.setStart(range.start());
        view.setEnd(range.end());
        view.setStartAt(range.startAt());
        view.setEndAt(range.endAt());
        view.setReason(reason);
        view.setAffected(affected.stream().map(row -> reservationService.toVO(row, adminId, now)).toList());
        log.info("停用预览 roomId={} {}~{} {}~{} 影响预约数={} 操作人={}",
                room.getId(), range.startDate(), range.endDate(), range.start(), range.end(), affected.size(), adminId);
        return view;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomBlockVO create(String adminId, RoomBlockDTO request) {
        userDirectoryService.requireAdmin(adminId);
        Room room = roomService.findRoom(request.getRoomId());
        String requestId = Validators.text(request.getRequestId(), "请求标识", 100, 8);

        // 幂等重放：同键同内容的重复提交直接返回原记录
        RoomBlock previous = findByRequestId(requestId, adminId);
        long now = TimeUtils.now();
        BlockRange range = blockRange(request, previous != null ? Long.MIN_VALUE : now);
        String reason = Validators.text(request.getReason(), "停用原因", 200);
        String fingerprint = fingerprint(room.getId(), range, reason);
        if (previous != null) {
            if (!previous.getFingerprint().equals(fingerprint)) {
                log.warn("停用幂等冲突 adminId={} requestId={} 同键不同内容", adminId, requestId);
                throw BizException.idempotencyMismatch("同一请求标识不能用于不同停用安排");
            }
            RoomBlockVO view = blockVOAssembler.toVO(previous, now);
            view.setReplayed(true);
            log.info("停用幂等重放 adminId={} requestId={} 命中停用={}", adminId, requestId, previous.getId());
            return view;
        }

        scopeLockService.lockRoom(room.getId());
        ensureNoOverlap(room.getId(), range, now);
        List<Reservation> affected = affectedReservations(room.getId(), range, now);
        if (request.getPreviewVersion() == null || !request.getPreviewVersion().equals(previewVersion(fingerprint, affected))) {
            log.warn("停用版本校验失败 roomId={} 操作人={} 影响预约数={}（预览后预约情况已变化或未携带版本号）",
                    room.getId(), adminId, affected.size());
            throw BizException.previewChanged("预约情况已变化，请重新预览并确认停用");
        }

        RoomBlock block = new RoomBlock();
        block.setId(Ids.uuid());
        block.setRoomId(room.getId());
        block.setStartDate(LocalDate.parse(range.startDate()));
        block.setEndDate(LocalDate.parse(range.endDate()));
        block.setStartTime(range.start());
        block.setEndTime(range.end());
        block.setStartAt(range.startAt());
        block.setEndAt(range.endAt());
        block.setReason(reason);
        block.setRequestId(requestId);
        block.setFingerprint(fingerprint);
        block.setStatus("active");
        block.setCreatedBy(adminId);
        block.setCreatedAt(now);
        block.setCancelledCount(affected.size());
        roomBlockMapper.insert(block);

        // 停用与取消、通知、审计同一事务：要么全成功，要么全回滚
        for (Reservation row : affected) {
            row.setStatus("cancelled");
            row.setCancelledBy(adminId);
            row.setCancelledAt(now);
            row.setCancellationType("room-block");
            row.setBlockId(block.getId());
            row.setReason(reason);
            row.setStateChangedAt(now);
            reservationMapper.updateById(row);

            notificationService.push(row.getUserId(), row.getId(), "room-block-cancelled",
                    row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的预约因会议室停用已取消。原因：" + reason, now);
            auditService.record(adminId, row.getId(), "reservation.roomBlockCancel", reason);
        }
        auditService.record(adminId, block.getId(), "room.block.create", reason);
        log.info("创建停用 id={} roomId={} {}~{} {}~{} 连带取消预约={} 操作人={} 原因={}",
                block.getId(), block.getRoomId(), range.startDate(), range.endDate(),
                range.start(), range.end(), affected.size(), adminId, reason);
        return blockVOAssembler.toVO(block, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomBlockVO release(String adminId, String id, String reason) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        RoomBlock block = roomBlockMapper.selectById(id);
        if (block == null) {
            throw BizException.notFound("停用安排不存在");
        }

        scopeLockService.lockRoom(block.getRoomId());
        block = roomBlockMapper.selectById(id);
        boolean live = "active".equals(block.getStatus()) && block.getEndAt() > now;
        if (!live) {
            throw BizException.state("该停用已结束或解除，请刷新");
        }
        String trimmedReason = Validators.text(reason, "恢复原因", 200);

        block.setStatus("released");
        block.setReleasedAt(now);
        block.setReleasedBy(adminId);
        block.setReleaseReason(trimmedReason);
        roomBlockMapper.updateById(block);
        auditService.record(adminId, block.getId(), "room.block.release", trimmedReason);
        log.info("解除停用 id={} roomId={} 操作人={} 原因={}", block.getId(), block.getRoomId(), adminId, trimmedReason);
        return blockVOAssembler.toVO(block, now);
    }

    /* ---------------- 内部 ---------------- */

    private RoomBlock findByRequestId(String requestId, String adminId) {
        LambdaQueryWrapper<RoomBlock> query = Wrappers.<RoomBlock>lambdaQuery()
                .eq(RoomBlock::getRequestId, requestId)
                .eq(RoomBlock::getCreatedBy, adminId);
        List<RoomBlock> rows = roomBlockMapper.selectList(query);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 区间内已有停用安排时不允许重复提交。 */
    private void ensureNoOverlap(String roomId, BlockRange range, long now) {
        boolean overlapped = roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                        .eq(RoomBlock::getRoomId, roomId)
                        .eq(RoomBlock::getStatus, "active")
                        .lt(RoomBlock::getStartAt, range.endAt())
                        .gt(RoomBlock::getEndAt, range.startAt()))
                .stream()
                .anyMatch(block -> block.getEndAt() > now);
        if (overlapped) {
            throw BizException.conflict("该区间已有停用安排，请先查看现有记录");
        }
    }

    /** 会被这次停用影响的有效预约（待确认 + 已通过），按 id 排序保证版本号稳定。 */
    private List<Reservation> affectedReservations(String roomId, BlockRange range, long now) {
        return reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                        .eq(Reservation::getRoomId, roomId)
                        .in(Reservation::getStatus, "pending", "approved")
                        .lt(Reservation::getStartAt, range.endAt())
                        .gt(Reservation::getEndAt, range.startAt()))
                .stream()
                .filter(row -> ("pending".equals(row.getStatus()) && row.getStartAt() > now)
                        || ("approved".equals(row.getStatus()) && row.getEndAt() > now))
                .sorted(Comparator.comparing(Reservation::getId))
                .toList();
    }

    private String previewVersion(String fingerprint, List<Reservation> affected) {
        StringBuilder builder = new StringBuilder(fingerprint);
        for (Reservation row : affected) {
            builder.append('|').append(row.getId()).append(',').append(row.getStatus())
                    .append(',').append(row.getStartAt()).append(',').append(row.getEndAt());
        }
        return Digests.sha256Hex(builder.toString());
    }

    private String fingerprint(String roomId, BlockRange range, String reason) {
        return Digests.sha256Hex(String.join("\u0001", roomId, range.startDate(), range.endDate(),
                range.start(), range.end(), reason));
    }

    private BlockRange blockRange(RoomBlockDTO request, long now) {
        String startDate = Validators.date(request.getStartDate());
        String endDate = Validators.date(request.getEndDate());
        int startMinutes = Validators.minutes(request.getStart());
        int endMinutes = Validators.minutes(request.getEnd());
        long startAt = TimeUtils.at(startDate, request.getStart());
        long endAt = TimeUtils.at(endDate, request.getEnd());
        if (startMinutes < 8 * 60 || startMinutes >= 22 * 60 || endMinutes <= 8 * 60 || endMinutes > 22 * 60
                || startAt >= endAt || endAt <= now) {
            throw BizException.timeRange("停用须在08:00—22:00开放时段内，结束时间须晚于开始和当前时间");
        }
        return new BlockRange(startDate, endDate, request.getStart(), request.getEnd(), startAt, endAt);
    }

    private record BlockRange(String startDate, String endDate, String start, String end, long startAt, long endAt) {
    }
}

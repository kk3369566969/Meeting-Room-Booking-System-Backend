package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.RoomBlockMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.service.AllocationSolver;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.ReviewBatchService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.entity.ReviewBatch;
import com.campus.roombooking.mapper.ReviewBatchMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 批次结果落地器：逐条在事务内复核并写入最终状态。
 *
 * <p>求解基于快照，落库前必须重新校验：申请仍是待自动审核（未被撤回/人工处理）、
 * 房间仍存在且容量满足、时段无已确认预约与停用重叠。复核失败不误报成功，
 * 回退为未分配并说明原因。所有写入用条件更新（status = auto_pending）保证与并发
 * 撤回/教师预约/人工审核交错时最多一次状态转换。</p>
 */
@Slf4j
@Service
public class ReviewBatchApplier {

    public enum ApplyResult { ASSIGNED, UNASSIGNED, SKIPPED }

    private final ReservationMapper reservationMapper;
    private final RoomMapper roomMapper;
    private final RoomBlockMapper roomBlockMapper;
    private final ScopeLockService scopeLockService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final BookingProperties properties;

    public ReviewBatchApplier(ReservationMapper reservationMapper,
                              RoomMapper roomMapper,
                              RoomBlockMapper roomBlockMapper,
                              ScopeLockService scopeLockService,
                              NotificationService notificationService,
                              AuditService auditService,
                              BookingProperties properties) {
        this.reservationMapper = reservationMapper;
        this.roomMapper = roomMapper;
        this.roomBlockMapper = roomBlockMapper;
        this.scopeLockService = scopeLockService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional(rollbackFor = Exception.class)
    public ApplyResult apply(String reservationId, String roomId, String batchId, String solverStatus) {
        long now = TimeUtils.now();
        Reservation row = reservationMapper.selectById(reservationId);
        if (row == null || !"auto_pending".equals(row.getStatus())) {
            log.info("批次落地跳过（状态已变化） reservationId={} status={}", reservationId, row == null ? "null" : row.getStatus());
            return ApplyResult.SKIPPED;
        }
        if (roomId == null) {
            return markUnassigned(row, "本轮没有符合条件（容量 / 时段 / 换房意愿）的空闲会议室", batchId, now);
        }
        // 与教师直接预约、人工审核共用同一把房间锁，锁内复核冲突
        scopeLockService.lockRoom(roomId);
        row = reservationMapper.selectById(reservationId);
        if (row == null || !"auto_pending".equals(row.getStatus())) {
            return ApplyResult.SKIPPED;
        }
        String fail = recheck(row, roomId);
        if (fail != null) {
            return markUnassigned(row, fail, batchId, now);
        }

        Reservation patch = new Reservation();
        patch.setStatus("approved");
        patch.setRoomId(roomId);
        patch.setBatchId(batchId);
        patch.setFailReason(null);
        patch.setStateChangedAt(now);
        patch.setReviewedBy("system:batch");
        patch.setReviewedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, reservationId)
                .eq(Reservation::getStatus, "auto_pending"));
        if (updated == 0) {
            return ApplyResult.SKIPPED;
        }
        boolean swapped = row.getOriginalRoomId() != null && !row.getOriginalRoomId().equals(roomId);
        String window = row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime();
        try {
            notificationService.push(row.getUserId(), row.getId(), "reservation-approved",
                    roomId + " 会议室 " + window + " 的申请已自动审核通过，预约成功。"
                            + (swapped ? "已按您的换房意愿从 " + row.getOriginalRoomId() + " 改派到 " + roomId + " 会议室，"
                            + "请使用 " + roomId + " 的密码。" : "请在预约详情查看会议室密码。"), now);
        } catch (Exception e) {
            // 通知失败不影响分配结果，记录后由后续通知补偿处理（设计说明 §3.7）
            log.error("自动审核通过通知发送失败 id={} userId={}", row.getId(), row.getUserId(), e);
        }
        auditService.record("system:batch", row.getId(), "reservation.auto-approve",
                "batch=" + batchId + " room=" + roomId + (swapped ? " swappedFrom=" + row.getOriginalRoomId() : "")
                        + " solver=" + solverStatus);
        log.info("自动审核通过 id={} userId={} batch={} room={} 原选={} 换房={}",
                row.getId(), row.getUserId(), batchId, roomId, row.getOriginalRoomId(), swapped);
        return ApplyResult.ASSIGNED;
    }

    /** 自动审核判定为未能及时分配（开始时间已到或不足处理缓冲）。 */
    @Transactional(rollbackFor = Exception.class)
    public void markTimelyMissed(Reservation row, String failReason, long now) {
        Reservation patch = new Reservation();
        patch.setStatus("timely_missed");
        patch.setFailReason(failReason);
        patch.setStateChangedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, row.getId())
                .in(Reservation::getStatus, "auto_pending", "manual_pending"));
        if (updated == 0) {
            return;
        }
        try {
            notificationService.push(row.getUserId(), row.getId(), "reservation-timely-missed",
                    row.getRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请" + failReason + "，未能确认。请重新选择时间申请或联系管理员。", now);
        } catch (Exception e) {
            log.error("未能及时处理通知发送失败 id={} userId={}", row.getId(), row.getUserId(), e);
        }
        auditService.record("system:batch", row.getId(), "reservation.timely-missed", failReason);
        log.info("预约未能及时处理 id={} userId={} 原因={}", row.getId(), row.getUserId(), failReason);
    }

    private ApplyResult markUnassigned(Reservation row, String failReason, String batchId, long now) {
        Reservation patch = new Reservation();
        patch.setStatus("unassigned");
        patch.setFailReason(failReason);
        patch.setBatchId(batchId);
        patch.setStateChangedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, row.getId())
                .eq(Reservation::getStatus, "auto_pending"));
        if (updated == 0) {
            return ApplyResult.SKIPPED;
        }
        try {
            notificationService.push(row.getUserId(), row.getId(), "reservation-unassigned",
                    row.getOriginalRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请本轮未分配成功：" + failReason + "。建议更换时间重新申请或联系管理员。", now);
        } catch (Exception e) {
            log.error("未分配通知发送失败 id={} userId={}", row.getId(), row.getUserId(), e);
        }
        auditService.record("system:batch", row.getId(), "reservation.unassigned", "batch=" + batchId + " reason=" + failReason);
        log.info("自动审核未分配 id={} userId={} batch={} 原因={}", row.getId(), row.getUserId(), batchId, failReason);
        return ApplyResult.UNASSIGNED;
    }

    /** 锁内复核：房间存在、容量、无已确认预约重叠、无停用重叠。返回 null 表示通过。 */
    private String recheck(Reservation row, String roomId) {
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            return "会议室已不存在";
        }
        if (room.getCapacity() != null && row.getAttendees() != null && row.getAttendees() > room.getCapacity()) {
            return "会议室容量已变更，无法容纳 " + row.getAttendees() + " 人";
        }
        Long confirmed = reservationMapper.selectCount(Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getRoomId, roomId)
                .eq(Reservation::getStatus, "approved")
                .ne(Reservation::getId, row.getId())
                .lt(Reservation::getStartAt, row.getEndAt())
                .gt(Reservation::getEndAt, row.getStartAt()));
        if (confirmed != null && confirmed > 0) {
            return "该时段刚被其他已确认预约占用";
        }
        Long blocked = roomBlockMapper.selectCount(Wrappers.<RoomBlock>lambdaQuery()
                .eq(RoomBlock::getRoomId, roomId)
                .eq(RoomBlock::getStatus, "active")
                .lt(RoomBlock::getStartAt, row.getEndAt())
                .gt(RoomBlock::getEndAt, row.getStartAt()));
        if (blocked != null && blocked > 0) {
            return "会议室在所选时段停用";
        }
        return null;
    }
}

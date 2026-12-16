package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.ReviewBatch;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.ReviewBatchMapper;
import com.campus.roombooking.mapper.RoomBlockMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.service.AllocationSolver;
import com.campus.roombooking.service.ReviewBatchService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 自动审核批次实现（设计说明 §2、§6.4）。
 *
 * <p>批次号 = 截止时刻的 15 分钟整点（如 b202612161430）。先插入批次行占位（主键唯一，
 * 多实例/重复触发直接返回既有结果），再快照截止时刻前入库的待自动审核申请、求解、
 * 逐条落地。落地失败重试一次；整批异常记录 failed 与原因，不吞错。</p>
 */
@Slf4j
@Service
public class ReviewBatchServiceImpl implements ReviewBatchService {

    /** 处理中的批次超过该时长视为上次执行中断，允许重跑（落地是条件更新，重跑安全）。 */
    private static final long STALE_RUNNING_MILLIS = 4 * 60_000L;
    /** 手动触发允许的最大截止偏移：只允许指向不晚于下一个边界。 */
    private static final long MAX_TRIGGER_OFFSET = 15 * 60_000L;

    private final ReviewBatchMapper reviewBatchMapper;
    private final ReservationMapper reservationMapper;
    private final RoomMapper roomMapper;
    private final RoomBlockMapper roomBlockMapper;
    private final AllocationSolver allocationSolver;
    private final ReviewBatchApplier applier;
    private final UserDirectoryService userDirectoryService;
    private final BookingProperties properties;

    public ReviewBatchServiceImpl(ReviewBatchMapper reviewBatchMapper,
                                  ReservationMapper reservationMapper,
                                  RoomMapper roomMapper,
                                  RoomBlockMapper roomBlockMapper,
                                  AllocationSolver allocationSolver,
                                  ReviewBatchApplier applier,
                                  UserDirectoryService userDirectoryService,
                                  BookingProperties properties) {
        this.reviewBatchMapper = reviewBatchMapper;
        this.reservationMapper = reservationMapper;
        this.roomMapper = roomMapper;
        this.roomBlockMapper = roomBlockMapper;
        this.allocationSolver = allocationSolver;
        this.applier = applier;
        this.userDirectoryService = userDirectoryService;
        this.properties = properties;
    }

    @Override
    public ReviewBatch runBatch(long deadlineAt) {
        long now = TimeUtils.now();
        String batchId = TimeUtils.batchIdOf(TimeUtils.floorBatchAt(deadlineAt));
        long effectiveDeadline = TimeUtils.floorBatchAt(deadlineAt);

        ReviewBatch existing = reviewBatchMapper.selectById(batchId);
        if (existing != null) {
            boolean staleRunning = "running".equals(existing.getStatus())
                    && (existing.getStartedAt() == null || now - existing.getStartedAt() > STALE_RUNNING_MILLIS);
            if (!staleRunning) {
                log.info("批次已存在，跳过 batch={} status={}", batchId, existing.getStatus());
                return existing;
            }
            // 上轮执行中断：允许重跑，落地侧条件更新保证幂等
            ReviewBatch retry = new ReviewBatch();
            retry.setId(batchId);
            retry.setStatus("running");
            retry.setStartedAt(now);
            retry.setRetryCount((existing.getRetryCount() == null ? 0 : existing.getRetryCount()) + 1);
            reviewBatchMapper.updateById(retry);
            log.warn("批次上次执行中断，重跑 batch={} retry={}", batchId, retry.getRetryCount());
            existing.setRetryCount(retry.getRetryCount());
        } else {
            ReviewBatch batch = new ReviewBatch();
            batch.setId(batchId);
            batch.setDeadlineAt(effectiveDeadline);
            batch.setStartedAt(now);
            batch.setStatus("running");
            batch.setAssignedCount(0);
            batch.setTotalCount(0);
            batch.setRetryCount(0);
            try {
                reviewBatchMapper.insert(batch);
            } catch (DuplicateKeyException e) {
                log.info("批次并发创建冲突，跳过 batch={}", batchId);
                return reviewBatchMapper.selectById(batchId);
            }
        }

        try {
            doRun(batchId, now);
        } catch (Exception e) {
            log.error("批次执行失败 batch={}", batchId, e);
            finish(batchId, "failed", null, 0, 0, truncate("批次执行异常：" + e.getClass().getSimpleName()));
        }
        return reviewBatchMapper.selectById(batchId);
    }

    private void doRun(String batchId, long now) {
        long buffer = properties.batchBufferMillis();
        // 快照：本轮截止瞬间前已入库的待自动审核申请
        List<Reservation> snapshot = reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getStatus, "auto_pending")
                .le(Reservation::getCreatedAt, deadlineOf(batchId))
                .orderByAsc(Reservation::getCreatedAt));
        int total = snapshot.size();
        if (total == 0) {
            finish(batchId, "success", "OR_TOOLS:EMPTY", 0, 0, null);
            log.info("批次无可处理申请 batch={}", batchId);
            return;
        }

        List<Reservation> eligible = new ArrayList<>();
        int timelyMissed = 0;
        for (Reservation row : snapshot) {
            if (row.getStartAt() - now < buffer) {
                try {
                    applier.markTimelyMissed(row, "未能在开始前完成自动审核批次处理", now);
                    timelyMissed++;
                } catch (Exception e) {
                    log.error("标记未能及时分配失败 id={}", row.getId(), e);
                }
            } else {
                eligible.add(row);
            }
        }

        int assigned = 0;
        int unassigned = 0;
        String solverStatus = null;
        if (!eligible.isEmpty()) {
            List<Room> rooms = roomMapper.selectList(null);
            long windowStart = eligible.stream().mapToLong(Reservation::getStartAt).min().orElse(now);
            List<AllocationSolver.Block> blocked = new ArrayList<>();
            reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                            .eq(Reservation::getStatus, "approved")
                            .gt(Reservation::getEndAt, windowStart))
                    .forEach(r -> blocked.add(new AllocationSolver.Block(r.getRoomId(), r.getStartAt(), r.getEndAt())));
            roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                            .eq(RoomBlock::getStatus, "active")
                            .gt(RoomBlock::getEndAt, windowStart))
                    .forEach(b -> blocked.add(new AllocationSolver.Block(b.getRoomId(), b.getStartAt(), b.getEndAt())));

            List<AllocationSolver.Request> requests = new ArrayList<>();
            for (Reservation row : eligible) {
                requests.add(new AllocationSolver.Request(row.getId(), row.getStartAt(), row.getEndAt(),
                        row.getAttendees() == null ? 1 : row.getAttendees(),
                        row.getOriginalRoomId() == null ? row.getRoomId() : row.getOriginalRoomId(),
                        Boolean.TRUE.equals(row.getAcceptSwap()),
                        row.getPriority() == null ? 5 : row.getPriority(),
                        row.getCreatedAt()));
            }
            List<AllocationSolver.Room> roomItems = rooms.stream()
                    .map(r -> new AllocationSolver.Room(r.getId(), r.getCapacity())).toList();

            AllocationSolver.Solution solution = allocationSolver.solve(requests, roomItems, blocked);
            solverStatus = solution.solverStatus();
            Map<String, String> assignment = solution.assignment();
            for (Reservation row : eligible) {
                String roomId = assignment.get(row.getId());
                try {
                    ReviewBatchApplier.ApplyResult result;
                    try {
                        result = applier.apply(row.getId(), roomId, batchId, solverStatus);
                    } catch (ConcurrencyFailureException e) {
                        log.warn("批次落地锁竞争重试 id={} room={}", row.getId(), roomId);
                        result = applier.apply(row.getId(), roomId, batchId, solverStatus);
                    }
                    if (result == ReviewBatchApplier.ApplyResult.ASSIGNED) {
                        assigned++;
                    } else if (result == ReviewBatchApplier.ApplyResult.UNASSIGNED) {
                        unassigned++;
                    }
                } catch (Exception e) {
                    log.error("批次落地失败 id={} room={}", row.getId(), roomId, e);
                    unassigned++;
                }
            }
        }

        int settled = assigned + unassigned + timelyMissed;
        String status;
        String failReason = null;
        if (settled < total) {
            status = "partial";
            failReason = "有 " + (total - settled) + " 条申请未能落库（可能被并发撤回/人工处理）";
        } else if (assigned == total) {
            status = "success";
        } else if (assigned == 0 && total > 0) {
            status = "partial";
        } else {
            status = "partial";
        }
        finish(batchId, status, solverStatus, assigned, total, failReason);
        log.info("批次完成 batch={} 总数={} 成功={} 未分配={} 及时失败={} solver={} status={}",
                batchId, total, assigned, unassigned, timelyMissed, solverStatus, status);
    }

    private void finish(String batchId, String status, String solverStatus,
                        int assigned, int total, String failReason) {
        ReviewBatch patch = new ReviewBatch();
        patch.setId(batchId);
        patch.setStatus(status);
        patch.setSolverStatus(solverStatus);
        patch.setAssignedCount(assigned);
        patch.setTotalCount(total);
        patch.setFailReason(failReason);
        patch.setFinishedAt(TimeUtils.now());
        reviewBatchMapper.updateById(patch);
    }

    private long deadlineOf(String batchId) {
        // batchId 形如 b202612161430：解析回时间戳
        try {
            return TimeUtils.parseBatchId(batchId);
        } catch (Exception e) {
            ReviewBatch row = reviewBatchMapper.selectById(batchId);
            return row == null ? TimeUtils.now() : row.getDeadlineAt();
        }
    }

    private String truncate(String text) {
        return text != null && text.length() > 500 ? text.substring(0, 500) : text;
    }

    @Override
    public ReviewBatch triggerByAdmin(String adminId, Long deadlineAt) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        long target;
        if (deadlineAt == null) {
            target = TimeUtils.floorBatchAt(now);
        } else {
            long next = TimeUtils.nextBatchAt(now);
            if (deadlineAt < now - MAX_TRIGGER_OFFSET || deadlineAt > next) {
                throw com.campus.roombooking.common.exception.BizException.validation("批次截止时刻超出允许范围（当前 ~ 下一个 15 分钟边界）");
            }
            target = TimeUtils.floorBatchAt(deadlineAt);
        }
        return runBatch(target);
    }

    @Override
    public List<ReviewBatch> recent(String adminId, int limit) {
        userDirectoryService.requireAdmin(adminId);
        int size = Math.max(1, Math.min(limit, 50));
        return reviewBatchMapper.selectList(Wrappers.<ReviewBatch>lambdaQuery()
                .orderByDesc(ReviewBatch::getDeadlineAt)
                .last("LIMIT " + size));
    }
}

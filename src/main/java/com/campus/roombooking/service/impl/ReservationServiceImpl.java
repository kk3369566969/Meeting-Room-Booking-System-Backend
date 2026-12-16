package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.constant.BizLabels;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.Digests;
import com.campus.roombooking.common.util.Ids;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.dto.ReservationCreateDTO;
import com.campus.roombooking.dto.ReviewDTO;
import com.campus.roombooking.vo.ReservationVO;
import com.campus.roombooking.vo.RoomVO;
import com.campus.roombooking.entity.IdempotencyRecord;
import com.campus.roombooking.entity.Punishment;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.IdempotencyMapper;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.RoomBlockMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.PurposeClassifier;
import com.campus.roombooking.service.ReservationService;
import com.campus.roombooking.service.ReservationStatusService;
import com.campus.roombooking.service.RoomService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 预约实现。
 *
 * <p>创建流程（2026-12-16 自动审核改造）：
 * 幂等检查 → 权限/限制 → 时窗与容量校验 → 分流：
 * 教师：房间锁 → 冲突预检 → 原子插入直接确认（只与已确认预约冲突）；
 * 学生：提前量双条件校验（≥15 分钟 且 下一批+缓冲 ≤ 开始）→ 理由识别 →
 * auto_pending（进入 15 分钟批次）或 manual_pending（含糊/未知转人工，不锁房）。
 * 待处理申请不占用房间；最终分配由批次（ReviewBatchServiceImpl）在房间锁内落地。</p>
 */
@Slf4j
@Service
public class ReservationServiceImpl implements ReservationService {

    private final ReservationMapper reservationMapper;
    private final IdempotencyMapper idempotencyMapper;
    private final RoomMapper roomMapper;
    private final RoomBlockMapper roomBlockMapper;
    private final UserDirectoryService userDirectoryService;
    private final PunishmentService punishmentService;
    private final NotificationService notificationService;
    private final ReservationStatusService reservationStatusService;
    private final RoomService roomService;
    private final ScopeLockService scopeLockService;
    private final AuditService auditService;
    private final PurposeClassifier purposeClassifier;
    private final BookingProperties properties;

    public ReservationServiceImpl(ReservationMapper reservationMapper,
                                  IdempotencyMapper idempotencyMapper,
                                  RoomMapper roomMapper,
                                  RoomBlockMapper roomBlockMapper,
                                  UserDirectoryService userDirectoryService,
                                  PunishmentService punishmentService,
                                  NotificationService notificationService,
                                  ReservationStatusService reservationStatusService,
                                  RoomService roomService,
                                  ScopeLockService scopeLockService,
                                  AuditService auditService,
                                  PurposeClassifier purposeClassifier,
                                  BookingProperties properties) {
        this.reservationMapper = reservationMapper;
        this.idempotencyMapper = idempotencyMapper;
        this.roomMapper = roomMapper;
        this.roomBlockMapper = roomBlockMapper;
        this.userDirectoryService = userDirectoryService;
        this.punishmentService = punishmentService;
        this.notificationService = notificationService;
        this.reservationStatusService = reservationStatusService;
        this.roomService = roomService;
        this.scopeLockService = scopeLockService;
        this.auditService = auditService;
        this.purposeClassifier = purposeClassifier;
        this.properties = properties;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO create(String userId, ReservationCreateDTO request) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        long now = TimeUtils.now();

        String requestKey = Validators.text(request.getRequestId(), "请求标识", 100, 8);
        String fingerprint = fingerprint(request);
        String idempotencyId = Digests.sha256Hex(userId + ":" + requestKey);
        log.info("预约提交 userId={} roomId={} date={} {}-{} attendees={} acceptSwap={} requestId={}",
                userId, request.getRoomId(), request.getDate(), request.getStart(), request.getEnd(),
                request.getAttendees(), request.getAcceptSwap(), requestKey);

        // 1) 幂等：同键同内容直接返回原预约（响应丢失后重试不会变成冲突）
        IdempotencyRecord previous = idempotencyMapper.selectById(idempotencyId);
        if (previous != null) {
            if (!previous.getFingerprint().equals(fingerprint)) {
                log.warn("预约幂等冲突 userId={} requestId={} 同键不同内容", userId, requestKey);
                throw BizException.idempotencyMismatch("同一请求标识不能用于不同内容");
            }
            Reservation existing = reservationMapper.selectById(previous.getReservationId());
            ReservationVO view = toVO(existing, userId, now);
            view.setReplayed(true);
            log.info("预约幂等重放 userId={} requestId={} 命中预约={}", userId, requestKey, previous.getReservationId());
            return view;
        }

        // 2) 被限制期间不能新建预约
        Punishment restriction = punishmentService.activeOf(userId, now);
        if (restriction != null) {
            log.warn("预约被拒 userId={} 处于限制期至 {} 原因={}",
                    userId, TimeUtils.dateOf(restriction.getEndAt()), restriction.getReason());
            throw BizException.restricted("因违规记录，预约功能暂停至 " + TimeUtils.dateOf(restriction.getEndAt())
                    + "（原因：" + restriction.getReason() + "）。如有异议请在「我的 → 反馈中心」说明情况。");
        }

        // 3) 时窗与容量
        Room room = roomService.findRoom(request.getRoomId());
        Interval interval = validateInterval(request.getDate(), request.getStart(), request.getEnd(), now);
        checkCapacity(room, request.getAttendees());

        Reservation row = new Reservation();
        row.setId(Ids.uuid());
        row.setUserId(userId);
        row.setRoomId(room.getId());
        row.setOriginalRoomId(room.getId());
        row.setDateValue(LocalDate.parse(interval.date()));
        row.setStartTime(interval.start());
        row.setEndTime(interval.end());
        row.setStartAt(interval.startAt());
        row.setEndAt(interval.endAt());
        row.setResponsibleTeacher(Validators.text(request.getResponsibleTeacher(), "负责老师", 50));
        row.setBorrowerName(Validators.text(request.getBorrowerName(), "借用人", 50));
        row.setPurpose(Validators.text(request.getPurpose(), "用途", 200));
        row.setAttendees(request.getAttendees());
        row.setPhone(Validators.phone(request.getPhone()));
        row.setNotes(Validators.text(request.getNotes() == null ? "" : request.getNotes(), "备注", 500, 0));
        row.setApplicantName(user.getName());
        row.setStudentNo(user.getStudentNo());
        row.setIdentityType(user.getIdentityType());
        row.setCreatedAt(now);

        if ("teacher".equals(user.getIdentityType())) {
            // 教师免审核直接确认：只与已确认预约冲突（待审核申请不占房，不构成冲突）
            row.setStatus("approved");
            row.setAcceptSwap(false);
            scopeLockService.lockRoom(room.getId());
            reservationStatusService.sync(now, room.getId(), null);
            checkConflict(row, now, null);
            if (reservationMapper.insertIfNoConflict(row) == 0) {
                log.warn("预约写入冲突 userId={} roomId={} date={} {}-{}（预检后时段被抢占）",
                        userId, room.getId(), interval.date(), interval.start(), interval.end());
                throw BizException.conflict("该时间段刚被其他人预约，请刷新日程后重新选择");
            }
        } else {
            // 学生：双条件提前量 → 理由识别 → 待自动审核 / 待人工审核（均不占用房间）
            checkStudentLead(interval, now);
            String declaredType = normalizeDeclaredType(request.getPurposeType());
            PurposeClassifier.Result classified = purposeClassifier.classify(row.getPurpose(), declaredType);
            boolean acceptSwap = Boolean.TRUE.equals(request.getAcceptSwap());
            row.setAcceptSwap(acceptSwap);
            row.setDeclaredType(declaredType);
            row.setSpotCheck(classified.spotCheck());
            row.setCategory(classified.category());
            row.setPriority(classified.priority());
            row.setRuleVersion(classified.ruleVersion());
            if (classified.known()) {
                row.setStatus("auto_pending");
                row.setEstimatedBatchAt(TimeUtils.nextBatchAt(now));
            } else {
                long cutoff = properties.manualReviewCutoffMillis();
                if (interval.startAt() - now <= cutoff) {
                    throw BizException.validation("该借用理由需管理员人工审核，须至少提前"
                            + properties.getPolicy().getManualReviewCutoffMinutes()
                            + "分钟提交。请把理由写具体（如“2024级1班召开班会”），或更换更晚的时间："
                            + classified.reason());
                }
                row.setStatus("manual_pending");
                row.setFailReason(classified.reason());
            }

            // 预检只为给出友好提示，最终以批次分配时的锁内复核为准
            boolean blocked = hasBlockConflict(row, now);
            boolean confirmedConflict = hasApprovedConflict(row, now, null);
            if (blocked && !acceptSwap) {
                throw BizException.roomUnavailable("该会议室在所选时段停用，请选择其他空闲时间");
            }
            if (confirmedConflict && !acceptSwap) {
                Reservation occupied = overlapApproved(row, now, null);
                String window = occupied == null ? "所选时段"
                        : occupied.getStartTime() + "—" + occupied.getEndTime() + " ";
                throw BizException.conflict(window + "已被预约，请刷新日程后选择其他空闲时段；"
                        + "如果接受改派到其他符合条件的会议室，可勾选同意换房后再提交");
            }
            // 待处理申请不占用房间：直接插入，允许与已确认/其他待处理申请重叠共存
            reservationMapper.insert(row);
        }

        IdempotencyRecord record = new IdempotencyRecord();
        record.setId(idempotencyId);
        record.setUserId(userId);
        record.setFingerprint(fingerprint);
        record.setReservationId(row.getId());
        record.setCreatedAt(now);
        idempotencyMapper.insert(record);
        auditService.record(userId, row.getId(), "reservation.create", null);
        if (Boolean.TRUE.equals(row.getSpotCheck())) {
            // 声明类别与用途文本明显不符：仅标记抽查并留痕，不阻塞自动审核
            auditService.record(userId, row.getId(), "reservation.declare-mismatch",
                    "declared=" + row.getDeclaredType() + " purpose=" + row.getPurpose());
        }
        log.info("预约创建成功 id={} userId={} roomId={} date={} {}-{} status={} category={} priority={} 预计批次={}",
                row.getId(), userId, room.getId(), interval.date(), interval.start(), interval.end(),
                row.getStatus(), row.getCategory(), row.getPriority(),
                row.getEstimatedBatchAt() == null ? "-" : TimeUtils.clockOf(row.getEstimatedBatchAt()));

        return toVO(row, userId, now);
    }

    @Override
    public List<ReservationVO> mine(String userId, String status, String date) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        long now = TimeUtils.now();
        reservationStatusService.sync(now, null, userId);

        if (date != null && !date.isBlank()) {
            Validators.date(date);
        }
        LambdaQueryWrapper<Reservation> query = Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getUserId, userId)
                .eq(date != null && !date.isBlank(), Reservation::getDateValue, date != null && !date.isBlank() ? LocalDate.parse(date) : null)
                .orderByDesc(Reservation::getStartAt);

        Map<String, Room> rooms = roomCache();
        boolean admin = userDirectoryService.isAdmin(userId);
        return reservationMapper.selectList(query).stream()
                .filter(row -> status == null || status.isBlank() || effective(row, now).equals(status))
                .map(row -> toVO(row, userId, now, rooms, admin))
                .toList();
    }

    @Override
    public ReservationVO detail(String userId, String id) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        long now = TimeUtils.now();
        Reservation row = requireReservation(id);
        // 让「超时未签到」「待人工审核超时」在这条记录上立即落库，避免详情页与库里不一致。
        reservationStatusService.sync(now, row.getRoomId(), row.getUserId());
        return toVO(requireReservation(id), userId, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO cancel(String userId, String id) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        long now = TimeUtils.now();

        Reservation row = requireReservation(id);
        if (!row.getUserId().equals(userId)) {
            log.warn("越权取消被拒 userId={} 预约={} 归属={}", userId, id, row.getUserId());
            throw BizException.forbidden("只能取消本人的预约");
        }
        scopeLockService.lockRoom(row.getRoomId());
        row = requireReservation(id);

        String status = row.getStatus();
        boolean pendingish = "pending".equals(status) || "auto_pending".equals(status) || "manual_pending".equals(status);
        if (pendingish) {
            // 待审核申请可随时撤回，不受 5 小时限制；条件更新保证与批次/人工审核交错时只有一次状态转换
            Reservation patch = new Reservation();
            patch.setStatus("cancelled");
            patch.setCancelledBy(userId);
            patch.setCancelledAt(now);
            patch.setCancellationType("self");
            patch.setReason("本人撤回申请");
            patch.setStateChangedAt(now);
            int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                    .eq(Reservation::getId, id)
                    .in(Reservation::getStatus, "pending", "auto_pending", "manual_pending"));
            if (updated == 0) {
                throw BizException.state("申请状态已变化，请刷新后重试");
            }
            auditService.record(userId, row.getId(), "reservation.withdraw", null);
            log.info("预约已撤回 id={} userId={} roomId={} date={} {}-{} 原状态={}",
                    row.getId(), userId, row.getRoomId(), row.getDateValue(), row.getStartTime(), row.getEndTime(), status);
            return toVO(requireReservation(id), userId, now);
        }

        if (!"approved".equals(effective(row, now))) {
            throw BizException.state("仅能取消待审核或预约成功的有效预约");
        }
        long lead = properties.cancellationLeadMillis();
        if (row.getStartAt() - now < lead) {
            log.warn("超过自助取消时限 userId={} 预约={} 距开始={}分钟", userId, id, (row.getStartAt() - now) / 60000);
            throw BizException.cancellationCutoff("须至少提前" + properties.getPolicy().getSelfCancellationLeadHours()
                    + "小时取消预约；距会议开始不足" + properties.getPolicy().getSelfCancellationLeadHours()
                    + "小时，请联系" + properties.getPolicy().getManager().getName()
                    + "处理，QQ：" + properties.getPolicy().getManager().getQq());
        }

        Reservation patch = new Reservation();
        patch.setStatus("cancelled");
        patch.setCancelledBy(userId);
        patch.setCancelledAt(now);
        patch.setCancellationType("self");
        patch.setReason("本人取消");
        patch.setStateChangedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, id)
                .eq(Reservation::getStatus, "approved"));
        if (updated == 0) {
            throw BizException.state("状态已变化，请刷新后重试");
        }
        auditService.record(userId, row.getId(), "reservation.cancel", null);
        log.info("预约已取消（本人） id={} userId={} roomId={} date={} {}-{}",
                row.getId(), userId, row.getRoomId(), row.getDateValue(), row.getStartTime(), row.getEndTime());
        return toVO(requireReservation(id), userId, now);
    }

    @Override
    public List<ReservationVO> adminList(String adminId, String roomId, String date, String status, String applicant) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        reservationStatusService.sync(now, roomId == null || roomId.isBlank() ? null : roomId, null);

        String day = date == null || date.isBlank() ? null : Validators.date(date);
        LambdaQueryWrapper<Reservation> query = Wrappers.<Reservation>lambdaQuery()
                .eq(roomId != null && !roomId.isBlank(), Reservation::getRoomId, roomId)
                .eq(day != null, Reservation::getDateValue, day == null ? null : LocalDate.parse(day))
                .orderByDesc(Reservation::getCreatedAt);

        String keyword = applicant == null ? "" : applicant.trim();
        Map<String, Room> rooms = roomCache();
        return reservationMapper.selectList(query).stream()
                .filter(row -> status == null || status.isBlank() || effective(row, now).equals(status))
                .filter(row -> keyword.isEmpty()
                        || contains(row.getApplicantName(), keyword)
                        || contains(row.getStudentNo(), keyword)
                        || contains(row.getBorrowerName(), keyword)
                        || contains(row.getResponsibleTeacher(), keyword))
                .map(row -> toVO(row, adminId, now, rooms, true))
                .toList();
    }

    @Override
    public ReservationVO adminDetail(String adminId, String id) {
        userDirectoryService.requireAdmin(adminId);
        return toVO(requireReservation(id), adminId, TimeUtils.now());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO review(String adminId, String id, ReviewDTO request) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        String action = request.getAction() != null && !request.getAction().isBlank()
                ? request.getAction().trim() : request.getDecision();
        log.info("人工审核预约 adminId={} 预约={} 动作={}", adminId, id, action);

        Reservation row = requireReservation(id);
        scopeLockService.lockRoom(row.getRoomId());
        row = requireReservation(id);

        if (!isManualState(row.getStatus())) {
            log.warn("人工审核被拒 adminId={} 预约={} 状态={}", adminId, id, row.getStatus());
            throw BizException.state("申请已处理或无需人工审核，请刷新");
        }
        long cutoff = properties.manualReviewCutoffMillis();
        if (row.getStartAt() - now <= cutoff) {
            throw BizException.state("距会议开始已不足" + properties.getPolicy().getManualReviewCutoffMinutes()
                    + "分钟，超过人工审核时限，申请将自动转为未能及时审核");
        }

        if ("supplement".equals(action)) {
            String note = Validators.text(request.getReason(), "补充要求", 300);
            Reservation patch = new Reservation();
            patch.setSupplementNote(note);
            patch.setStateChangedAt(now);
            reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                    .eq(Reservation::getId, id)
                    .in(Reservation::getStatus, "pending", "manual_pending"));
            notificationService.push(row.getUserId(), row.getId(), "reservation-supplement",
                    row.getRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请需要补充借用理由：" + note + "。请到预约详情补充后重新提交审核。", now);
            auditService.record(adminId, row.getId(), "reservation.request-supplement", note);
            log.info("要求补充理由 id={} adminId={} 说明={}", id, adminId, note);
            return toVO(requireReservation(id), adminId, now);
        }

        if (!"approve".equals(action) && !"reject".equals(action) && !"assign".equals(action)) {
            throw BizException.validation("审核动作无效，仅支持 approve / reject / assign / supplement");
        }

        String trimmedReason = "";
        if ("reject".equals(action)) {
            trimmedReason = Validators.text(request.getReason(), "拒绝原因", 500);
        } else if ("assign".equals(action)) {
            String targetRoomId = Validators.text(request.getRoomId(), "指定房间", 190);
            Room target = roomService.findRoom(targetRoomId);
            if (target.getCapacity() != null && row.getAttendees() > target.getCapacity()) {
                throw BizException.capacity("指定会议室容量 " + target.getCapacity() + " 人，容纳不下 " + row.getAttendees() + " 人");
            }
            Reservation probe = new Reservation();
            probe.setRoomId(targetRoomId);
            probe.setStartAt(row.getStartAt());
            probe.setEndAt(row.getEndAt());
            if (hasBlockConflict(probe, now)) {
                throw BizException.roomUnavailable("指定会议室在所选时段停用");
            }
            if (hasApprovedConflict(probe, now, row.getId())) {
                throw BizException.conflict("指定会议室在该时段已被其他已确认预约占用");
            }
            Reservation patch = new Reservation();
            patch.setRoomId(targetRoomId);
            patch.setStatus("approved");
            patch.setReviewedBy(adminId);
            patch.setReviewedAt(now);
            patch.setFailReason(null);
            patch.setReason(request.getReason() == null || request.getReason().isBlank() ? null : request.getReason().trim());
            patch.setStateChangedAt(now);
            int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                    .eq(Reservation::getId, id)
                    .in(Reservation::getStatus, "pending", "manual_pending"));
            if (updated == 0) {
                throw BizException.state("申请状态已变化，请刷新");
            }
            notificationService.push(row.getUserId(), row.getId(), "reservation-approved",
                    targetRoomId + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                            + " 的申请已审核通过并指定到 " + targetRoomId + " 会议室，预约成功。请在预约详情查看会议室密码。", now);
            auditService.record(adminId, row.getId(), "reservation.assign",
                    "room=" + targetRoomId + (patch.getReason() == null ? "" : " reason=" + patch.getReason()));
            log.info("人工审核指定房间 id={} adminId={} room={}", id, adminId, targetRoomId);
            return toVO(requireReservation(id), adminId, now);
        } else if ("approve".equals(action)) {
            User applicant = userDirectoryService.find(row.getUserId());
            if (applicant == null || !"approved".equals(applicant.getVerification())
                    || !"student".equals(applicant.getIdentityType())) {
                throw BizException.identityRequired("申请人的学生资格已不符合要求");
            }
            // 审批放行前再校验一次：期间可能有房间被停用或时段被占用（只与已确认预约冲突）
            checkCapacity(roomService.findRoom(row.getRoomId()), row.getAttendees());
            if (hasBlockConflict(row, now)) {
                throw BizException.roomUnavailable("该会议室在所选时段停用，请改用「指定其他会议室」或拒绝");
            }
            if (hasApprovedConflict(row, now, row.getId())) {
                throw BizException.conflict("该时段已被其他已确认预约占用，请改用「指定其他会议室」或拒绝");
            }
        }

        Reservation patch = new Reservation();
        patch.setStatus("approve".equals(action) ? "approved" : "rejected");
        patch.setReviewedBy(adminId);
        patch.setReviewedAt(now);
        patch.setReason(trimmedReason.isEmpty() ? null : trimmedReason);
        patch.setFailReason(null);
        patch.setStateChangedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, id)
                .in(Reservation::getStatus, "pending", "manual_pending"));
        if (updated == 0) {
            throw BizException.state("申请已处理或已失效，请刷新");
        }
        row = requireReservation(id);

        notificationService.push(row.getUserId(), row.getId(), "reservation-" + row.getStatus(),
                "approved".equals(row.getStatus())
                        ? row.getRoomId() + " 会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                        + " 的申请已审核通过，预约成功。请在预约详情查看会议室密码。"
                        : row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                        + " 的申请未通过审核。原因：" + trimmedReason,
                now);
        auditService.record(adminId, row.getId(), "reservation." + action, trimmedReason);
        log.info("审核完成 id={} adminId={} 结果={} 申请人={} roomId={} date={} {}-{}",
                row.getId(), adminId, row.getStatus(), row.getUserId(), row.getRoomId(),
                row.getDateValue(), row.getStartTime(), row.getEndTime());
        return toVO(row, adminId, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO supplement(String userId, String id, String purpose) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        long now = TimeUtils.now();
        String text = Validators.text(purpose, "补充借用理由", 200);

        Reservation row = requireReservation(id);
        if (!row.getUserId().equals(userId)) {
            throw BizException.forbidden("只能补充本人的申请");
        }
        if (!"manual_pending".equals(row.getStatus())) {
            throw BizException.state("仅待人工审核的申请可以补充理由");
        }
        scopeLockService.lockRoom(row.getRoomId());
        row = requireReservation(id);
        if (!"manual_pending".equals(row.getStatus())) {
            throw BizException.state("申请状态已变化，请刷新");
        }
        if (row.getStartAt() <= now) {
            throw BizException.state("会议已开始，无法补充理由");
        }
        PurposeClassifier.Result classified = purposeClassifier.classify(text);
        Reservation patch = new Reservation();
        patch.setPurpose(text);
        patch.setDeclaredType(null);
        patch.setSpotCheck(classified.spotCheck());
        patch.setCategory(classified.category());
        patch.setPriority(classified.priority());
        patch.setRuleVersion(classified.ruleVersion());
        patch.setSupplementNote(null);
        patch.setStateChangedAt(now);
        if (classified.known()) {
            patch.setStatus("auto_pending");
            patch.setFailReason(null);
            patch.setEstimatedBatchAt(TimeUtils.nextBatchAt(now));
        } else {
            patch.setStatus("manual_pending");
            patch.setFailReason(classified.reason());
        }
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, id)
                .eq(Reservation::getStatus, "manual_pending"));
        if (updated == 0) {
            throw BizException.state("申请状态已变化，请刷新");
        }
        auditService.record(userId, row.getId(), "reservation.supplement", classified.category());
        log.info("补充理由 id={} userId={} 新类别={} 新状态={}", id, userId, classified.category(),
                classified.known() ? "auto_pending" : "manual_pending");
        return toVO(requireReservation(id), userId, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO adminCancel(String adminId, String id, String reason) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();

        Reservation row = requireReservation(id);
        scopeLockService.lockRoom(row.getRoomId());
        row = requireReservation(id);

        if (!isLive(row, now)) {
            throw BizException.state("该预约已结束或已处理，不能重复取消");
        }
        String trimmedReason = Validators.text(reason, "取消原因", 200);
        log.info("管理员取消预约 adminId={} 预约={} 原因={}", adminId, id, trimmedReason);

        Reservation patch = new Reservation();
        patch.setStatus("cancelled");
        patch.setCancelledBy(adminId);
        patch.setCancelledAt(now);
        patch.setCancellationType("admin");
        patch.setReason(trimmedReason);
        patch.setStateChangedAt(now);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, id)
                .in(Reservation::getStatus, "approved", "pending", "auto_pending", "manual_pending"));
        if (updated == 0) {
            throw BizException.state("该预约已结束或已处理，不能重复取消");
        }
        row = requireReservation(id);

        notificationService.push(row.getUserId(), row.getId(), "admin-cancelled",
                row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                        + " 的预约已由管理员取消。原因：" + trimmedReason, now);
        auditService.record(adminId, row.getId(), "admin.cancelReservation", trimmedReason);
        log.info("预约已取消（管理员） id={} adminId={} 申请人={} roomId={} date={} {}-{} 原因={}",
                row.getId(), adminId, row.getUserId(), row.getRoomId(), row.getDateValue(),
                row.getStartTime(), row.getEndTime(), trimmedReason);
        return toVO(row, adminId, now);
    }

    @Override
    public ReservationVO toVO(Reservation row, String actorId, long now) {
        return toVO(row, actorId, now, null, userDirectoryService.isAdmin(actorId));
    }

    /* ---------------- 内部 ---------------- */

    private ReservationVO toVO(Reservation row, String actorId, long now, Map<String, Room> rooms, boolean admin) {
        String status = effective(row, now);
        boolean live = isLive(row, now);
        boolean owner = row.getUserId().equals(actorId);
        long lead = properties.cancellationLeadMillis();
        boolean pendingish = isPendingState(status);

        ReservationVO view = new ReservationVO();
        view.setId(row.getId());
        view.setUserId(row.getUserId());
        view.setRoomId(row.getRoomId());
        view.setDate(row.getDateValue() == null ? null : row.getDateValue().toString());
        view.setStart(row.getStartTime());
        view.setEnd(row.getEndTime());
        view.setStartAt(row.getStartAt());
        view.setEndAt(row.getEndAt());
        view.setResponsibleTeacher(row.getResponsibleTeacher());
        view.setBorrowerName(row.getBorrowerName());
        view.setPurpose(row.getPurpose());
        view.setAttendees(row.getAttendees());
        view.setPhone(row.getPhone());
        view.setNotes(row.getNotes());
        view.setApplicantName(row.getApplicantName());
        view.setStudentNo(row.getStudentNo());
        view.setIdentityType(row.getIdentityType());
        view.setStatus(status);
        // 已通过且已签到的记录，库里状态仍是 approved，但对外文案要说「已签到」，
        // 否则用户签到成功后状态标签还是「预约成功」，看不出签到是否生效。
        boolean checkedIn = "approved".equals(status) && row.getCheckinAt() != null;
        view.setStatusText(checkedIn ? "已签到" : BizLabels.reservationStatus(status));
        view.setCreatedAt(row.getCreatedAt());
        view.setStateChangedAt(row.getStateChangedAt());
        view.setReviewedBy(row.getReviewedBy());
        view.setReviewedAt(row.getReviewedAt());
        view.setReason(row.getReason());
        view.setCancelledBy(row.getCancelledBy());
        view.setCancelledAt(row.getCancelledAt());
        view.setCancellationType(row.getCancellationType());
        view.setBlockId(row.getBlockId());
        // 待审核申请可随时撤回，不受 5 小时限制；已确认预约按提前量判断
        view.setCanCancel(owner && (pendingish || ("approved".equals(status) && row.getStartAt() - now >= lead)));
        view.setCanAdminCancel(admin && live);
        view.setCancelDeadline(row.getStartAt() - lead);

        long checkinWindow = properties.checkinWindowMillis();
        view.setCheckinAt(row.getCheckinAt());
        view.setHasCheckinPhoto(row.getCheckinPhoto() != null && !row.getCheckinPhoto().isBlank());
        view.setCheckinDistance(row.getCheckinDistance());
        view.setCheckinDeadline(row.getStartAt() + checkinWindow);
        // 只有本人、已通过、尚未签到、且落在「开始 ~ 开始+15 分钟」内才给签到入口。
        view.setCanCheckin(owner && "approved".equals(status) && row.getCheckinAt() == null
                && now >= row.getStartAt() && now <= row.getStartAt() + checkinWindow);
        if ("approved".equals(status) && (owner || admin)) {
            view.setAccessCode(row.getRoomId() + "1234#");
        }

        // 自动审核与换房信息
        String original = row.getOriginalRoomId() == null ? row.getRoomId() : row.getOriginalRoomId();
        view.setOriginalRoomId(original);
        view.setSwapped("approved".equals(status) && !original.equals(row.getRoomId()));
        view.setAcceptSwap(Boolean.TRUE.equals(row.getAcceptSwap()));
        view.setCategory(row.getCategory());
        view.setCategoryText(BizLabels.purposeCategory(row.getCategory()));
        view.setPriority(row.getPriority());
        view.setRuleVersion(row.getRuleVersion());
        view.setBatchId(row.getBatchId());
        view.setEstimatedBatchAt(row.getEstimatedBatchAt());
        view.setFailReason(row.getFailReason());
        view.setSupplementNote(row.getSupplementNote());
        view.setDeclaredType(row.getDeclaredType());
        view.setSpotCheck(Boolean.TRUE.equals(row.getSpotCheck()));

        view.setRoom(toRoomVO(rooms == null ? roomMapper.selectById(row.getRoomId()) : rooms.get(row.getRoomId())));
        return view;
    }

    private RoomVO toRoomVO(Room room) {
        if (room == null) {
            return null;
        }
        RoomVO view = new RoomVO();
        view.setId(room.getId());
        view.setNumber(room.getNumber());
        view.setCapacity(room.getCapacity());
        view.setLocation(room.getLocation());
        view.setEquipment(room.getEquipment());
        view.setOpen(room.getOpenTime());
        view.setPhoto(room.getPhoto());
        view.setPhotoNote(room.getPhotoNote());
        view.setSettingsVersion(room.getSettingsVersion());
        view.setLatitude(room.getLatitude());
        view.setLongitude(room.getLongitude());
        return view;
    }

    /** 一次性把房间资料读进内存，避免列表页逐行查库。 */
    private Map<String, Room> roomCache() {
        Map<String, Room> cache = new HashMap<>();
        for (Room room : roomMapper.selectList(null)) {
            cache.put(room.getId(), room);
        }
        return cache;
    }

    private Reservation requireReservation(String id) {
        Reservation row = id == null ? null : reservationMapper.selectById(id);
        if (row == null) {
            throw BizException.notFound("预约不存在");
        }
        return row;
    }

    /** 按时间推算真实状态，库里的 status 可能是上一次写事务留下的旧值。 */
    private String effective(Reservation row, long now) {
        String status = row.getStatus();
        if ("pending".equals(status) && row.getStartAt() <= now) {
            return "expired";
        }
        if ("auto_pending".equals(status) && row.getStartAt() <= now) {
            return "timely_missed";
        }
        if ("manual_pending".equals(status) && now >= row.getStartAt() - properties.manualReviewCutoffMillis()) {
            return "timely_missed";
        }
        if ("approved".equals(status)) {
            // 开始后超过签到窗口仍未签到 → 视为放弃使用，时段已让给他人。
            if (row.getCheckinAt() == null && now >= row.getStartAt() + properties.checkinWindowMillis()) {
                return "no_show";
            }
            if (row.getEndAt() <= now) {
                return "completed";
            }
        }
        return status;
    }

    private boolean isPendingState(String status) {
        return "pending".equals(status) || "auto_pending".equals(status) || "manual_pending".equals(status);
    }

    private boolean isManualState(String status) {
        return "manual_pending".equals(status) || "pending".equals(status);
    }

    private boolean isLive(Reservation row, long now) {
        String status = effective(row, now);
        return isPendingState(status) || "approved".equals(status);
    }

    private Interval validateInterval(String date, String start, String end, long now) {
        String day = Validators.date(date);
        int startMinutes = Validators.minutes(start);
        int endMinutes = Validators.minutes(end);
        if (startMinutes < 8 * 60 || endMinutes > 22 * 60 || startMinutes >= endMinutes) {
            throw BizException.timeRange("请选择同一天 08:00—22:00 内开始早于结束的时间");
        }
        long startAt = TimeUtils.at(day, start);
        long endAt = TimeUtils.at(day, end);
        if (startAt <= now) {
            throw BizException.pastTime("开始时间必须晚于服务器当前北京时间");
        }
        var window = properties.window(now);
        if (day.compareTo(window.getLast()) > 0) {
            throw BizException.bookingWindow("仅可预约含今天在内的" + window.getDays() + "天（今天至" + window.getLast()
                    + "）；更晚日期请联系" + window.getManager().name() + "申请，QQ：" + window.getManager().qq());
        }
        return new Interval(day, start, end, startAt, endAt);
    }

    /**
     * 学生预约提前量双条件：开始 ≥ 提交+15 分钟，且下一批次+处理缓冲 ≤ 开始。
     * 不满足直接拒绝并给出最早可约时间（不做即时处理通道）。
     */
    private void checkStudentLead(Interval interval, long now) {
        long minLead = properties.minLeadMillis();
        if (interval.startAt() < now + minLead) {
            throw BizException.validation("学生预约须至少提前" + properties.getPolicy().getMinLeadMinutes()
                    + "分钟提交；请选择 " + TimeUtils.clockOf(now + minLead) + " 之后开始的时段");
        }
        long nextBatch = TimeUtils.nextBatchAt(now);
        long buffer = properties.batchBufferMillis();
        if (nextBatch + buffer > interval.startAt()) {
            long earliest = nextBatch + buffer;
            throw BizException.validation("下一批自动审核在 " + TimeUtils.clockOf(nextBatch) + " 执行（处理约需 "
                    + properties.getPolicy().getBatchBufferMinutes() + " 分钟），距离会议开始已来不及；"
                    + "最早可约 " + TimeUtils.clockOf(earliest) + " 之后开始的时段");
        }
    }

    private void checkCapacity(Room room, Integer attendees) {
        if (attendees == null || attendees <= 0) {
            throw BizException.validation("预计人数须为正整数");
        }
        if (room.getCapacity() != null && attendees > room.getCapacity()) {
            throw BizException.capacity("人数超过会议室容量 " + room.getCapacity() + " 人");
        }
    }

    /** 停用区间是否与给定房间时段重叠（当日仍有效）。 */
    private boolean hasBlockConflict(Reservation row, long now) {
        return roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                        .eq(RoomBlock::getRoomId, row.getRoomId())
                        .eq(RoomBlock::getStatus, "active")
                        .lt(RoomBlock::getStartAt, row.getEndAt())
                        .gt(RoomBlock::getEndAt, row.getStartAt()))
                .stream()
                .anyMatch(block -> block.getEndAt() > now);
    }

    /** 已确认（approved）预约是否与给定房间时段重叠；pending 系列不再视为占用。 */
    private boolean hasApprovedConflict(Reservation row, long now, String exceptId) {
        return overlapApproved(row, now, exceptId) != null;
    }

    private Reservation overlapApproved(Reservation row, long now, String exceptId) {
        List<Reservation> sameRoom = reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getRoomId, row.getRoomId())
                .eq(Reservation::getStatus, "approved")
                .lt(Reservation::getStartAt, row.getEndAt())
                .gt(Reservation::getEndAt, row.getStartAt()));
        return sameRoom.stream()
                .filter(other -> exceptId == null || !other.getId().equals(exceptId))
                .filter(other -> isLive(other, now))
                .findFirst()
                .orElse(null);
    }

    private void checkConflict(Reservation row, long now, String exceptId) {
        if (hasBlockConflict(row, now)) {
            throw BizException.roomUnavailable("该会议室在所选时段停用，请选择其他空闲时间");
        }
        Reservation occupied = overlapApproved(row, now, exceptId);
        if (occupied != null) {
            throw BizException.conflict(occupied.getStartTime() + "—" + occupied.getEndTime()
                    + " 已被预约，请刷新日程后选择其他空闲时段");
        }
    }

    /** 只对业务字段取摘要，客户端角色/最终状态不参与权威决策。 */
    private String fingerprint(ReservationCreateDTO request) {
        String payload = String.join("\u0001",
                nvl(request.getRoomId()),
                nvl(request.getDate()),
                nvl(request.getStart()),
                nvl(request.getEnd()),
                nvl(request.getPurpose()),
                nvl(request.getResponsibleTeacher()),
                nvl(request.getBorrowerName()),
                request.getAttendees() == null ? "" : String.valueOf(request.getAttendees()),
                nvl(request.getPhone()),
                nvl(request.getNotes()),
                String.valueOf(Boolean.TRUE.equals(request.getAcceptSwap())),
                nvl(request.getPurposeType()));
        return Digests.sha256Hex(payload);
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /** 归一化用户声明的用途类别：空白返回 null（走关键词兜底），其余保留原值交由识别器判定。 */
    private String normalizeDeclaredType(String purposeType) {
        if (purposeType == null || purposeType.isBlank()) {
            return null;
        }
        String value = purposeType.trim();
        return value.length() > 40 ? value.substring(0, 40) : value;
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.contains(keyword);
    }

    private record Interval(String date, String start, String end, long startAt, long endAt) {
    }
}

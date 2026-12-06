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
 * <p>创建流程：幂等检查 → 权限/限制 → 时窗与容量校验 → 加房间锁 → 冲突预检
 * → 数据库原子插入 → 写幂等记录与审计。预检只为给出更友好的提示，最终以提交点的
 * 原子判定为准。</p>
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
        log.info("预约提交 userId={} roomId={} date={} {}-{} attendees={} requestId={}",
                userId, request.getRoomId(), request.getDate(), request.getStart(), request.getEnd(),
                request.getAttendees(), requestKey);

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
        // 教师免审核，学生提交后待确认
        row.setStatus("teacher".equals(user.getIdentityType()) ? "approved" : "pending");
        row.setCreatedAt(now);

        // 4) 同房间串行后做一次友好提示用的预检，最终由原子插入判定
        scopeLockService.lockRoom(room.getId());
        // 关键：先把该房间「超时未签到」的预约落库为 no_show。
        // 冲突判定读的是库里的 status，不先落库的话，被释放的时段仍会被当成已占用。
        reservationStatusService.sync(now, room.getId(), null);
        checkConflict(row, now, null);
        if (reservationMapper.insertIfNoConflict(row) == 0) {
            log.warn("预约写入冲突 userId={} roomId={} date={} {}-{}（预检后时段被抢占）",
                    userId, room.getId(), interval.date(), interval.start(), interval.end());
            throw BizException.conflict("该时间段刚被其他人预约，请刷新日程后重新选择");
        }

        IdempotencyRecord record = new IdempotencyRecord();
        record.setId(idempotencyId);
        record.setUserId(userId);
        record.setFingerprint(fingerprint);
        record.setReservationId(row.getId());
        record.setCreatedAt(now);
        idempotencyMapper.insert(record);
        auditService.record(userId, row.getId(), "reservation.create", null);
        log.info("预约创建成功 id={} userId={} roomId={} date={} {}-{} status={} 需审核={}",
                row.getId(), userId, room.getId(), interval.date(), interval.start(), interval.end(),
                row.getStatus(), "pending".equals(row.getStatus()));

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
        // 让「超时未签到」在这条记录上立即落库，避免详情页显示 no_show 而库里还是 approved。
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

        if (!isLive(row, now)) {
            throw BizException.state("仅能取消待确认或预约成功的有效预约");
        }
        long lead = properties.cancellationLeadMillis();
        if (row.getStartAt() - now < lead) {
            log.warn("超过自助取消时限 userId={} 预约={} 距开始={}分钟", userId, id, (row.getStartAt() - now) / 60000);
            throw BizException.cancellationCutoff("须至少提前" + properties.getPolicy().getSelfCancellationLeadHours()
                    + "小时取消预约；距会议开始不足" + properties.getPolicy().getSelfCancellationLeadHours()
                    + "小时，请联系" + properties.getPolicy().getManager().getName()
                    + "处理，QQ：" + properties.getPolicy().getManager().getQq());
        }

        row.setStatus("cancelled");
        row.setCancelledBy(userId);
        row.setCancelledAt(now);
        row.setCancellationType("self");
        row.setReason("本人取消");
        row.setStateChangedAt(now);
        reservationMapper.updateById(row);
        auditService.record(userId, row.getId(), "reservation.cancel", null);
        log.info("预约已取消（本人） id={} userId={} roomId={} date={} {}-{}",
                row.getId(), userId, row.getRoomId(), row.getDateValue(), row.getStartTime(), row.getEndTime());
        return toVO(row, userId, now);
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
    public ReservationVO review(String adminId, String id, String decision, String reason) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        log.info("审核预约 adminId={} 预约={} 决定={}", adminId, id, decision);

        Reservation row = requireReservation(id);
        scopeLockService.lockRoom(row.getRoomId());
        row = requireReservation(id);

        if (!"pending".equals(row.getStatus()) || row.getStartAt() <= now) {
            log.warn("审核被拒 adminId={} 预约={} 状态={} 已过期={}", adminId, id, row.getStatus(), row.getStartAt() <= now);
            throw BizException.state("申请已处理或已失效，请刷新");
        }
        if (!"approve".equals(decision) && !"reject".equals(decision)) {
            throw BizException.validation("审核决定无效");
        }

        String trimmedReason = "";
        if ("reject".equals(decision)) {
            trimmedReason = Validators.text(reason, "拒绝原因", 500);
        } else {
            User applicant = userDirectoryService.find(row.getUserId());
            if (applicant == null || !"approved".equals(applicant.getVerification())
                    || !"student".equals(applicant.getIdentityType())) {
                throw BizException.identityRequired("申请人的学生资格已不符合要求");
            }
            // 审批放行前再校验一次：期间可能有房间被停用或时段被占用
            validateInterval(row.getDateValue().toString(), row.getStartTime(), row.getEndTime(), now);
            checkCapacity(roomService.findRoom(row.getRoomId()), row.getAttendees());
            checkConflict(row, now, row.getId());
        }

        row.setStatus("approve".equals(decision) ? "approved" : "rejected");
        row.setReviewedBy(adminId);
        row.setReviewedAt(now);
        row.setReason(trimmedReason.isEmpty() ? null : trimmedReason);
        row.setStateChangedAt(now);
        reservationMapper.updateById(row);

        notificationService.push(row.getUserId(), row.getId(), "reservation-" + row.getStatus(),
                "approved".equals(row.getStatus())
                        ? row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                        + " 的申请已审核通过，预约成功。请在预约详情查看会议室密码。"
                        : row.getRoomId() + "会议室 " + row.getDateValue() + " " + row.getStartTime() + "—" + row.getEndTime()
                        + " 的申请未通过审核。原因：" + trimmedReason,
                now);
        auditService.record(adminId, row.getId(), "reservation." + decision, trimmedReason);
        log.info("审核完成 id={} adminId={} 结果={} 申请人={} roomId={} date={} {}-{}",
                row.getId(), adminId, row.getStatus(), row.getUserId(), row.getRoomId(),
                row.getDateValue(), row.getStartTime(), row.getEndTime());
        return toVO(row, adminId, now);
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

        row.setStatus("cancelled");
        row.setCancelledBy(adminId);
        row.setCancelledAt(now);
        row.setCancellationType("admin");
        row.setReason(trimmedReason);
        row.setStateChangedAt(now);
        reservationMapper.updateById(row);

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
        view.setCanCancel(owner && live && row.getStartAt() - now >= lead);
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
        if ("pending".equals(row.getStatus()) && row.getStartAt() <= now) {
            return "expired";
        }
        if ("approved".equals(row.getStatus())) {
            // 开始后超过签到窗口仍未签到 → 视为放弃使用，时段已让给他人。
            if (row.getCheckinAt() == null && now >= row.getStartAt() + properties.checkinWindowMillis()) {
                return "no_show";
            }
            if (row.getEndAt() <= now) {
                return "completed";
            }
        }
        return row.getStatus();
    }

    private boolean isLive(Reservation row, long now) {
        String status = effective(row, now);
        return "pending".equals(status) || "approved".equals(status);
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

    private void checkCapacity(Room room, Integer attendees) {
        if (attendees == null || attendees <= 0) {
            throw BizException.validation("预计人数须为正整数");
        }
        if (room.getCapacity() != null && attendees > room.getCapacity()) {
            throw BizException.capacity("人数超过会议室容量 " + room.getCapacity() + " 人");
        }
    }

    private void checkConflict(Reservation row, long now, String exceptId) {
        boolean blocked = roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                        .eq(RoomBlock::getRoomId, row.getRoomId())
                        .eq(RoomBlock::getStatus, "active")
                        .lt(RoomBlock::getStartAt, row.getEndAt())
                        .gt(RoomBlock::getEndAt, row.getStartAt()))
                .stream()
                .anyMatch(block -> block.getEndAt() > now);
        if (blocked) {
            throw BizException.roomUnavailable("该会议室在所选时段停用，请选择其他空闲时间");
        }

        List<Reservation> sameRoom = reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getRoomId, row.getRoomId())
                .in(Reservation::getStatus, "pending", "approved")
                .lt(Reservation::getStartAt, row.getEndAt())
                .gt(Reservation::getEndAt, row.getStartAt()));
        Reservation occupied = sameRoom.stream()
                .filter(other -> !other.getId().equals(exceptId))
                .filter(other -> isLive(other, now))
                .findFirst()
                .orElse(null);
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
                nvl(request.getNotes()));
        return Digests.sha256Hex(payload);
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.contains(keyword);
    }

    private record Interval(String date, String start, String end, long startAt, long endAt) {
    }
}

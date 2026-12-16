package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.common.util.Validators;
import com.campus.roombooking.dto.RoomSaveDTO;
import com.campus.roombooking.vo.AdminRoomsVO;
import com.campus.roombooking.vo.OccupiedSlotVO;
import com.campus.roombooking.vo.RoomBlockVO;
import com.campus.roombooking.vo.RoomVO;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.entity.User;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.RoomBlockMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.service.AuditService;
import com.campus.roombooking.service.RoomBlockVOAssembler;
import com.campus.roombooking.service.RoomService;
import com.campus.roombooking.service.ScopeLockService;
import com.campus.roombooking.service.UserDirectoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会议室实现。
 *
 * <p>日程只返回「起止 + 标签」，不含预约人信息；停用记录只有管理员能看到。</p>
 */
@Slf4j
@Service
public class RoomServiceImpl implements RoomService {

    private static final int OPEN_FROM = 8 * 60;
    private static final int OPEN_TO = 22 * 60;
    private static final String DEFAULT_OPEN = "08:00—22:00";

    private final RoomMapper roomMapper;
    private final ReservationMapper reservationMapper;
    private final RoomBlockMapper roomBlockMapper;
    private final UserDirectoryService userDirectoryService;
    private final ScopeLockService scopeLockService;
    private final AuditService auditService;
    private final RoomBlockVOAssembler blockVOAssembler;
    private final BookingProperties properties;

    public RoomServiceImpl(RoomMapper roomMapper,
                           ReservationMapper reservationMapper,
                           RoomBlockMapper roomBlockMapper,
                           UserDirectoryService userDirectoryService,
                           ScopeLockService scopeLockService,
                           AuditService auditService,
                           RoomBlockVOAssembler blockVOAssembler,
                           BookingProperties properties) {
        this.roomMapper = roomMapper;
        this.reservationMapper = reservationMapper;
        this.roomBlockMapper = roomBlockMapper;
        this.userDirectoryService = userDirectoryService;
        this.scopeLockService = scopeLockService;
        this.auditService = auditService;
        this.blockVOAssembler = blockVOAssembler;
        this.properties = properties;
    }

    @Override
    public List<RoomVO> listForDate(String userId, String date) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        return buildSchedule(allRooms(), Validators.date(date), TimeUtils.now());
    }

    @Override
    public RoomVO detailForDate(String userId, String roomId, String date) {
        User user = userDirectoryService.require(userId);
        userDirectoryService.requireVerified(user);
        Room room = findRoom(roomId);
        return buildSchedule(List.of(room), Validators.date(date), TimeUtils.now()).get(0);
    }

    @Override
    public AdminRoomsVO adminRooms(String adminId) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        List<Room> rooms = allRooms();

        Map<String, List<RoomBlock>> blocksByRoom = new HashMap<>();
        for (RoomBlock block : roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                .orderByDesc(RoomBlock::getCreatedAt))) {
            blocksByRoom.computeIfAbsent(block.getRoomId(), key -> new ArrayList<>()).add(block);
        }

        List<RoomVO> views = rooms.stream().map(room -> {
            RoomVO view = toVO(room);
            List<RoomBlockVO> blocks = blocksByRoom.getOrDefault(room.getId(), List.of()).stream()
                    .map(block -> blockVOAssembler.toVO(block, now))
                    .toList();
            view.setBlocks(blocks);
            return view;
        }).toList();

        AdminRoomsVO result = new AdminRoomsVO();
        result.setServerNow(now);
        result.setBookingWindow(properties.window(now));
        result.setRooms(views);
        return result;
    }

    @Override
    public Room findRoom(String roomId) {
        Room room = roomId == null ? null : roomMapper.selectById(roomId);
        if (room == null) {
            throw BizException.notFound("会议室不存在");
        }
        return room;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomVO create(String adminId, RoomSaveDTO request) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        scopeLockService.lockGlobal();

        String id = Validators.text(blankToNull(request.getId()) != null ? request.getId() : request.getNumber(), "会议室编号", 50);
        String number = Validators.text(blankToNull(request.getNumber()) != null ? request.getNumber() : id, "会议室名称", 50);
        boolean duplicated = roomMapper.selectCount(Wrappers.<Room>lambdaQuery()
                .eq(Room::getId, id).or().eq(Room::getNumber, number)) > 0;
        if (duplicated) {
            throw BizException.conflict("会议室编号或名称已存在");
        }

        Room room = new Room();
        room.setId(id);
        room.setNumber(number);
        room.setCapacity(Validators.roomCapacity(request.getCapacity()));
        room.setLocation(Validators.text(request.getLocation(), "位置", 200));
        room.setEquipment(Validators.text(request.getEquipment(), "设备", 200));
        room.setOpenTime(Validators.text(blankToDefault(request.getOpen(), DEFAULT_OPEN), "开放时间", 50));
        room.setPhoto(Validators.roomPhoto(request.getPhoto()));
        room.setPhotoNote(Validators.optionalText(request.getPhotoNote(), "图片说明", 200));
        room.setSettingsVersion("admin-" + now);
        roomMapper.insert(room);

        auditService.record(adminId, room.getId(), "room.create", null);
        log.info("新增会议室 id={} 名称={} 容量={} 操作人={}", room.getId(), room.getNumber(), room.getCapacity(), adminId);
        return toVO(room);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomVO update(String adminId, String roomId, RoomSaveDTO request) {
        userDirectoryService.requireAdmin(adminId);
        long now = TimeUtils.now();
        scopeLockService.lockRoom(roomId);

        Room room = findRoom(roomId);
        String number = Validators.text(blankToDefault(request.getNumber(), room.getNumber()), "会议室名称", 50);
        int capacity = Validators.roomCapacity(request.getCapacity());

        boolean duplicated = roomMapper.selectCount(Wrappers.<Room>lambdaQuery()
                .eq(Room::getNumber, number).ne(Room::getId, room.getId())) > 0;
        if (duplicated) {
            throw BizException.conflict("会议室名称已存在");
        }

        // 新容量不能小于该会议室已有有效预约的人数
        boolean overCapacity = reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                        .eq(Reservation::getRoomId, room.getId())
                        .in(Reservation::getStatus, "pending", "approved"))
                .stream()
                .filter(row -> isLive(row, now))
                .anyMatch(row -> row.getAttendees() != null && row.getAttendees() > capacity);
        if (overCapacity) {
            throw BizException.capacity("新容量小于该会议室已有预约人数，不能修改");
        }

        room.setNumber(number);
        room.setCapacity(capacity);
        room.setLocation(Validators.text(request.getLocation(), "位置", 200));
        room.setEquipment(Validators.text(request.getEquipment(), "设备", 200));
        room.setOpenTime(Validators.text(blankToDefault(request.getOpen(), room.getOpenTime()), "开放时间", 50));
        room.setPhoto(Validators.roomPhoto(request.getPhoto()));
        room.setPhotoNote(Validators.optionalText(request.getPhotoNote(), "图片说明", 200));
        room.setSettingsVersion("admin-" + now);
        roomMapper.updateById(room);

        auditService.record(adminId, room.getId(), "room.update", null);
        log.info("修改会议室 id={} 名称={} 容量={} 操作人={}", room.getId(), room.getNumber(), room.getCapacity(), adminId);
        return toVO(room);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String adminId, String roomId) {
        userDirectoryService.requireAdmin(adminId);
        scopeLockService.lockGlobal();
        Room room = findRoom(roomId);

        boolean hasReservation = reservationMapper.selectCount(Wrappers.<Reservation>lambdaQuery()
                .eq(Reservation::getRoomId, room.getId())) > 0;
        boolean hasBlock = roomBlockMapper.selectCount(Wrappers.<RoomBlock>lambdaQuery()
                .eq(RoomBlock::getRoomId, room.getId())) > 0;
        if (hasReservation || hasBlock) {
            log.warn("删除会议室被拒 id={} 有预约={} 有停用记录={}", room.getId(), hasReservation, hasBlock);
            throw BizException.roomInUse("该会议室已有预约或停用记录，不能删除");
        }
        roomMapper.deleteById(room.getId());
        auditService.record(adminId, room.getId(), "room.delete", null);
        log.info("删除会议室 id={} 名称={} 操作人={}", room.getId(), room.getNumber(), adminId);
    }

    /* ---------------- 内部 ---------------- */

    private List<Room> allRooms() {
        return roomMapper.selectList(Wrappers.<Room>lambdaQuery().orderByAsc(Room::getNumber));
    }

    private List<RoomVO> buildSchedule(List<Room> rooms, String day, long now) {
        if (rooms.isEmpty()) {
            return List.of();
        }
        List<String> roomIds = rooms.stream().map(Room::getId).toList();
        long dayStart = TimeUtils.at(day, "08:00");
        long dayEnd = TimeUtils.at(day, "22:00");

        List<Reservation> reservations = reservationMapper.selectList(Wrappers.<Reservation>lambdaQuery()
                .in(Reservation::getRoomId, roomIds)
                .eq(Reservation::getDateValue, java.time.LocalDate.parse(day))
                .in(Reservation::getStatus, "pending", "auto_pending", "manual_pending", "approved"));
        List<RoomBlock> blocks = roomBlockMapper.selectList(Wrappers.<RoomBlock>lambdaQuery()
                .in(RoomBlock::getRoomId, roomIds)
                .eq(RoomBlock::getStatus, "active")
                .lt(RoomBlock::getStartAt, dayEnd)
                .gt(RoomBlock::getEndAt, dayStart)
                .gt(RoomBlock::getEndAt, now));

        List<RoomVO> result = new ArrayList<>();
        for (Room room : rooms) {
            List<OccupiedSlotVO> slots = new ArrayList<>();
            reservations.stream()
                    .filter(row -> room.getId().equals(row.getRoomId()) && isLive(row, now))
                    .forEach(row -> slots.add(new OccupiedSlotVO(row.getStartTime(), row.getEndTime(),
                            "approved".equals(row.getStatus()) ? "已占用" : "待审核")));
            blocks.stream()
                    .filter(block -> room.getId().equals(block.getRoomId()))
                    .forEach(block -> slots.add(new OccupiedSlotVO(
                            TimeUtils.clockOf(Math.max(dayStart, block.getStartAt())),
                            TimeUtils.clockOf(Math.min(dayEnd, block.getEndAt())),
                            "停用")));
            slots.sort(Comparator.comparing(OccupiedSlotVO::getStart));

            RoomVO view = toVO(room);
            view.setOccupied(slots);
            result.add(view);
        }
        return result;
    }

    @Override
    public RoomVO toVO(Room room) {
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
        return view;
    }

    /** 待审核（pending/auto_pending/manual_pending）过时即失效；approved 超时未签到视为已释放。 */
    private boolean isLive(Reservation row, long now) {
        if ("pending".equals(row.getStatus()) || "auto_pending".equals(row.getStatus())) {
            return row.getStartAt() > now;
        }
        if ("manual_pending".equals(row.getStatus())) {
            return now < row.getStartAt() - properties.manualReviewCutoffMillis();
        }
        if ("approved".equals(row.getStatus())) {
            // 开始后超过签到窗口仍未签到 → 时段已释放，日程不应再显示「已占用」。
            if (row.getCheckinAt() == null && now >= row.getStartAt() + properties.checkinWindowMillis()) {
                return false;
            }
            return row.getEndAt() > now;
        }
        return false;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}

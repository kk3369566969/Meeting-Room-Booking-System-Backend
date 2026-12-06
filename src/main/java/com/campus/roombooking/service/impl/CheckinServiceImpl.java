package com.campus.roombooking.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.roombooking.common.constant.BizLabels;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.common.util.GeoUtils;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.config.BookingProperties;
import com.campus.roombooking.dto.CheckinDTO;
import com.campus.roombooking.entity.Reservation;
import com.campus.roombooking.entity.Room;
import com.campus.roombooking.mapper.ReservationMapper;
import com.campus.roombooking.mapper.RoomMapper;
import com.campus.roombooking.service.CheckinService;
import com.campus.roombooking.service.ReservationService;
import com.campus.roombooking.service.UserDirectoryService;
import com.campus.roombooking.vo.ReservationVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 签到实现。
 *
 * <p>校验顺序是刻意安排的：先判身份和状态（便宜且能给出准确提示），再判时间窗，
 * 最后才判定位——定位是唯一可能因为环境失败的一步，放在最后能减少用户白拍一次照片。</p>
 */
@Slf4j
@Service
public class CheckinServiceImpl implements CheckinService {

    /** 照片字符数上限（base64 后约 1.5MB 原图），防止有人传整段视频进来。 */
    private static final int PHOTO_MAX_CHARS = 2_000_000;

    private final ReservationMapper reservationMapper;
    private final RoomMapper roomMapper;
    private final ReservationService reservationService;
    private final UserDirectoryService userDirectoryService;
    private final BookingProperties properties;

    public CheckinServiceImpl(ReservationMapper reservationMapper,
                              RoomMapper roomMapper,
                              ReservationService reservationService,
                              UserDirectoryService userDirectoryService,
                              BookingProperties properties) {
        this.reservationMapper = reservationMapper;
        this.roomMapper = roomMapper;
        this.reservationService = reservationService;
        this.userDirectoryService = userDirectoryService;
        this.properties = properties;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReservationVO checkin(String userId, String reservationId, CheckinDTO request) {
        long now = TimeUtils.now();
        Reservation row = reservationMapper.selectById(reservationId);
        if (row == null) {
            throw BizException.notFound("预约不存在");
        }
        if (!row.getUserId().equals(userId)) {
            throw BizException.forbidden("只能为本人预约签到");
        }
        if (row.getCheckinAt() != null) {
            throw BizException.checkinDone("该预约已完成签到，无需重复操作");
        }
        if (!"approved".equals(row.getStatus())) {
            throw BizException.state("该预约当前状态为「" + BizLabels.reservationStatus(row.getStatus()) + "」，不可签到");
        }

        // 时间窗：开始 ~ 开始+15 分钟
        long window = properties.checkinWindowMillis();
        int windowMinutes = properties.getPolicy().getCheckinWindowMinutes();
        if (now < row.getStartAt()) {
            throw BizException.checkinWindow("会议尚未开始，请在 " + TimeUtils.clockOf(row.getStartAt()) + " 之后签到");
        }
        if (now > row.getStartAt() + window) {
            throw BizException.checkinWindow("已超过签到时限（开始后 " + windowMinutes + " 分钟），该时段已释放给其他人");
        }

        // 照片：必填，只接受图片 data URL
        String photo = request == null ? null : request.getPhoto();
        if (photo == null || photo.isBlank()) {
            throw BizException.validation("请先拍摄现场照片再签到");
        }
        if (!photo.startsWith("data:image/")) {
            throw BizException.validation("照片格式无法识别，请重新拍摄");
        }
        if (photo.length() > PHOTO_MAX_CHARS) {
            throw BizException.photoSize("照片过大（上限约 1.5MB），请重新拍摄");
        }

        // 定位：必填，坐标系必须与房间基准点一致（GCJ-02）
        Double lat = request.getLatitude();
        Double lng = request.getLongitude();
        if (lat == null || lng == null) {
            throw BizException.validation("未获取到定位，请允许小程序使用位置信息后重试");
        }
        Room room = roomMapper.selectById(row.getRoomId());
        int distance = 0;
        if (room != null && room.getLatitude() != null && room.getLongitude() != null) {
            distance = GeoUtils.distanceMeters(room.getLatitude(), room.getLongitude(), lat, lng);
            int radius = properties.checkinRadiusMeters();
            if (distance > radius) {
                log.info("签到超距拒绝 userId={} 预约={} roomId={} 距离={}米 阈值={}米",
                        userId, reservationId, row.getRoomId(), distance, radius);
                throw BizException.checkinDistance("当前位置距 " + row.getRoomId() + " 会议室约 " + distance
                        + " 米，超出 " + radius + " 米范围，请到达会议室后再签到");
            }
        } else {
            // 房间没配坐标时退化为「只记录不校验」，并留痕提醒运维补坐标。
            log.warn("会议室未配置签到坐标，跳过距离校验 roomId={}", row.getRoomId());
        }

        // 条件更新：并发下只有一个请求能写入，另一个命中 0 行。
        Reservation patch = new Reservation();
        patch.setCheckinAt(now);
        patch.setCheckinPhoto(photo);
        patch.setCheckinLat(lat);
        patch.setCheckinLng(lng);
        patch.setCheckinDistance(distance);
        int updated = reservationMapper.update(patch, Wrappers.<Reservation>lambdaUpdate()
                .eq(Reservation::getId, reservationId)
                .eq(Reservation::getStatus, "approved")
                .isNull(Reservation::getCheckinAt));
        if (updated == 0) {
            throw BizException.checkinDone("签到状态已变化，请刷新后重试");
        }

        log.info("签到成功 id={} userId={} roomId={} date={} {}-{} 距离={}米 照片字符数={}",
                reservationId, userId, row.getRoomId(), row.getDateValue(), row.getStartTime(),
                row.getEndTime(), distance, photo.length());

        return reservationService.toVO(reservationMapper.selectById(reservationId), userId, TimeUtils.now());
    }

    @Override
    public String photo(String actorId, String reservationId) {
        Reservation row = reservationMapper.selectById(reservationId);
        if (row == null) {
            throw BizException.notFound("预约不存在");
        }
        if (!row.getUserId().equals(actorId) && !userDirectoryService.isAdmin(actorId)) {
            throw BizException.forbidden("无权查看该签到照片");
        }
        if (row.getCheckinPhoto() == null || row.getCheckinPhoto().isBlank()) {
            throw BizException.notFound("该预约还没有签到照片");
        }
        return row.getCheckinPhoto();
    }
}

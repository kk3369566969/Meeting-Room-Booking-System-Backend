package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.CheckinDTO;
import com.campus.roombooking.service.CheckinService;
import com.campus.roombooking.vo.ReservationVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 会议签到：到场确认与签到照片。
 *
 * <p>与「取消」不同，签到必须由预约人本人在会议开始后的现场完成，
 * 管理员不能代签——否则签到就失去了「人确实到了」的意义。</p>
 */
@RestController
@RequestMapping("/api/reservations")
public class CheckinController {

    private final CheckinService checkinService;

    public CheckinController(CheckinService checkinService) {
        this.checkinService = checkinService;
    }

    /**
     * 提交签到。
     *
     * <p>前置条件：预约状态为「预约成功」、操作人是预约人本人、当前时间落在
     * 会议开始后 15 分钟内、已拍摄现场照片、定位在会议室 200 米内。</p>
     *
     * <p>错误码：<br>
     * 400 VALIDATION — 缺照片或格式不对、缺定位；<br>
     * 403 FORBIDDEN — 不是本人；<br>
     * 409 STATE — 状态不是「预约成功」；<br>
     * 409 CHECKIN_DONE — 已经签到过；<br>
     * 409 CHECKIN_WINDOW — 未到时间或已过签到时限（时段已释放）；<br>
     * 409 CHECKIN_DISTANCE — 定位超出会议室 200 米；<br>
     * 413 PHOTO_SIZE — 照片超过约 1.5MB。</p>
     */
    @PostMapping("/{id}/checkin")
    public ApiResponse<ReservationVO> checkin(@PathVariable String id, @RequestBody CheckinDTO request) {
        return ApiResponse.ok(checkinService.checkin(UserContext.requireUserId(), id, request));
    }

    /**
     * 读取签到照片（data URL）。
     *
     * <p>照片是 base64 大字段，故意不放进列表/详情响应，避免详情页被几百 KB 拖慢。
     * 仅预约人本人或管理员可取；未签到返回 404。</p>
     */
    @GetMapping("/{id}/checkin-photo")
    public ApiResponse<Map<String, String>> photo(@PathVariable String id) {
        return ApiResponse.ok(Map.of("photo", checkinService.photo(UserContext.requireUserId(), id)));
    }
}

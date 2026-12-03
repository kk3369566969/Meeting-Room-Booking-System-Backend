package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.common.util.TimeUtils;
import com.campus.roombooking.vo.RoomVO;
import com.campus.roombooking.service.RoomService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 会议室与公开日程（师生视角）。
 *
 * <p>占用条只返回 {@code {start,end,label}}：不含预约人、电话、用途，
 * 也不区分「待确认」与「已通过」，避免从日程反推他人信息。</p>
 */
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    /**
     * 指定日期的全部会议室及占用情况。
     *
     * <p>需已完成身份核验；date 为 yyyy-MM-dd，缺省取当天。有效预约显示「已占用」，
     * 停用区间显示「停用」并裁剪到 08:00—22:00 开放时段内。</p>
     */
    @GetMapping
    public ApiResponse<List<RoomVO>> list(@RequestParam(required = false) String date) {
        String target = date == null || date.isBlank() ? TimeUtils.dateOf(TimeUtils.now()) : date;
        return ApiResponse.ok(roomService.listForDate(UserContext.requireUserId(), target));
    }

    /**
     * 单个会议室在指定日期的详情。
     *
     * <p>用于预约页确认时段是否可选；只查询不预留时段，最终以提交结果为准。</p>
     */
    @GetMapping("/{roomId}")
    public ApiResponse<RoomVO> detail(@PathVariable String roomId, @RequestParam(required = false) String date) {
        String target = date == null || date.isBlank() ? TimeUtils.dateOf(TimeUtils.now()) : date;
        return ApiResponse.ok(roomService.detailForDate(UserContext.requireUserId(), roomId, target));
    }
}

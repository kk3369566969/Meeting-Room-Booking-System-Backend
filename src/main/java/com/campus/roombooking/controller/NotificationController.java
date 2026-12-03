package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.vo.NotificationVO;
import com.campus.roombooking.service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 站内通知（本人视角）。
 *
 * <p>通知覆盖：审核通过/拒绝、到点未审核失效、管理员取消、会议室停用取消、
 * 使用限制与解除。只能读自己的通知。</p>
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /**
     * 本人通知列表（按时间倒序），含已读状态。
     */
    @GetMapping
    public ApiResponse<List<NotificationVO>> mine() {
        return ApiResponse.ok(notificationService.mine(UserContext.requireUserId()));
    }

    /**
     * 标记单条通知已读。
     *
     * <p>已读时间只记第一次；重复调用不会改动。操作他人通知返回 404。</p>
     */
    @PostMapping("/{id}/read")
    public ApiResponse<NotificationVO> read(@PathVariable String id) {
        return ApiResponse.ok(notificationService.read(UserContext.requireUserId(), id));
    }

    /**
     * 把某条预约下的所有未读通知一次性标记已读。
     *
     * <p>预约人查看成功结果页或详情页时调用；返回本次标记的条数，
     * 重复调用返回 readCount=0。</p>
     */
    @PostMapping("/reservation/{reservationId}/read")
    public ApiResponse<Map<String, Integer>> readByReservation(@PathVariable String reservationId) {
        int count = notificationService.readByReservation(UserContext.requireUserId(), reservationId);
        return ApiResponse.ok(Map.of("readCount", count));
    }
}

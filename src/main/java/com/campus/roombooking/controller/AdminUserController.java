package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.PunishDTO;
import com.campus.roombooking.dto.ReasonDTO;
import com.campus.roombooking.vo.AdminUserVO;
import com.campus.roombooking.vo.PunishmentVO;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户与使用限制管理（负责人视角）。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private final UserService userService;
    private final PunishmentService punishmentService;

    public AdminUserController(UserService userService, PunishmentService punishmentService) {
        this.userService = userService;
        this.punishmentService = punishmentService;
    }

    /**
     * 用户列表。
     *
     * <p>keyword 支持姓名/学工号模糊搜索；返回身份类型、核验状态、是否负责人、
     * 当前生效限制与最近 5 条限制历史。有生效限制的用户排在前面。</p>
     */
    @GetMapping("/users")
    public ApiResponse<List<AdminUserVO>> users(@RequestParam(required = false) String keyword) {
        return ApiResponse.ok(userService.adminUserList(UserContext.requireUserId(), keyword));
    }

    /**
     * 施加使用限制。
     *
     * <p>days 为 7—180 的整数，reason 1—200 字；不能对自己操作，
     * 目标用户已有生效限制时须先解除。成功后会推送站内通知。</p>
     */
    @PostMapping("/users/{userId}/punish")
    public ApiResponse<PunishmentVO> punish(@PathVariable String userId, @RequestBody PunishDTO request) {
        return ApiResponse.ok(punishmentService.punish(
                UserContext.requireUserId(), userId, request.getDays(), request.getReason()));
    }

    /**
     * 提前解除使用限制。
     *
     * <p>解除原因 1—200 字必填；已到期或已解除的记录返回 STATE。
     * 解除后用户立即可再次预约。</p>
     */
    @PostMapping("/punishments/{id}/release")
    public ApiResponse<PunishmentVO> release(@PathVariable String id, @RequestBody ReasonDTO request) {
        return ApiResponse.ok(punishmentService.release(UserContext.requireUserId(), id, request.getReason()));
    }
}

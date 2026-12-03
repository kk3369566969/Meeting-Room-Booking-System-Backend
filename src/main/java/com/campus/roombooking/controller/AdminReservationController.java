package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.ReasonDTO;
import com.campus.roombooking.dto.ReviewDTO;
import com.campus.roombooking.vo.ReservationVO;
import com.campus.roombooking.service.ReservationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 预约台账与审核（负责人视角）。
 */
@RestController
@RequestMapping("/api/admin/reservations")
public class AdminReservationController {

    private final ReservationService reservationService;

    public AdminReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    /**
     * 预约台账。
     *
     * <p>可按 roomId、date、status 精确筛选，applicant 支持姓名/学工号/借用人/负责老师模糊匹配，
     * 结果按提交时间倒序。查询前会把到点的记录落库为已失效/已完成。</p>
     */
    @GetMapping
    public ApiResponse<List<ReservationVO>> list(@RequestParam(required = false) String roomId,
                                                   @RequestParam(required = false) String date,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String applicant) {
        return ApiResponse.ok(reservationService.adminList(UserContext.requireUserId(), roomId, date, status, applicant));
    }

    /**
     * 预约详情（管理员可查看任意记录）。
     *
     * <p>包含完整联系方式、用途与处理记录，用于审核前的核对。</p>
     */
    @GetMapping("/{id}")
    public ApiResponse<ReservationVO> detail(@PathVariable String id) {
        return ApiResponse.ok(reservationService.adminDetail(UserContext.requireUserId(), id));
    }

    /**
     * 审核预约申请。
     *
     * <p>decision 只能是 approve / reject；reject 时 reason 必填（1—500 字）。
     * 通过前会重新校验申请人资格、时段与容量，任一不满足直接拒绝本次操作。
     * 已处理或已失效的申请返回 STATE，需刷新后重试。</p>
     */
    @PostMapping("/{id}/review")
    public ApiResponse<ReservationVO> review(@PathVariable String id, @RequestBody ReviewDTO request) {
        return ApiResponse.ok(reservationService.review(
                UserContext.requireUserId(), id, request.getDecision(), request.getReason()));
    }

    /**
     * 管理员取消预约。
     *
     * <p>取消原因 1—200 字必填；不受「提前 5 小时」限制，
     * 取消成功后会给预约人推送站内通知。</p>
     */
    @PostMapping("/{id}/cancel")
    public ApiResponse<ReservationVO> cancel(@PathVariable String id, @RequestBody ReasonDTO request) {
        return ApiResponse.ok(reservationService.adminCancel(UserContext.requireUserId(), id, request.getReason()));
    }
}

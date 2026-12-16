package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.ReservationCreateDTO;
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
 * 预约（师生视角）：创建、查询、取消。
 *
 * <p>所有接口的归属都取登录会话，路径里的 id 只用于定位资源，
 * 猜测他人的预约 ID 不会拿到数据。</p>
 */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    /**
     * 新建预约。
     *
     * <p>必填：roomId、date(yyyy-MM-dd)、start/end(HH:mm，08:00—22:00 内且开始早于结束)、
     * responsibleTeacher、borrowerName、purpose(1—200字)、attendees、phone、requestId(8—100字)。</p>
     *
     * <p>学生提交后为「待确认」，教师免审核直接为「预约成功」。
     * 同一 requestId 重放返回原预约；同一时段被占用返回 CONFLICT；
     * 被限制期间返回 RESTRICTED。</p>
     */
    @PostMapping
    public ApiResponse<ReservationVO> create(@RequestBody ReservationCreateDTO request) {
        return ApiResponse.ok(reservationService.create(UserContext.requireUserId(), request));
    }

    /**
     * 本人预约列表。
     *
     * <p>可按 status（pending/approved/rejected/cancelled/expired/completed）与
     * date 过滤，按开始时间倒序。返回前会先把到点的记录落库为已失效/已完成。</p>
     */
    @GetMapping("/mine")
    public ApiResponse<List<ReservationVO>> mine(@RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String date) {
        return ApiResponse.ok(reservationService.mine(UserContext.requireUserId(), status, date));
    }

    /**
     * 本人预约详情。
     *
     * <p>含会议室资料、取消截止时间；已通过的预约会带会议室密码 accessCode。
     * 查看他人预约返回 403。</p>
     */
    /**
     * 补充借用理由（仅待人工审核的本人申请）。
     * 重新识别：能自动识别则回到下一轮自动审核，否则继续待人工审核并给出新原因。
     */
    @PostMapping("/{id}/supplement")
    public ApiResponse<ReservationVO> supplement(@PathVariable String id, @RequestBody java.util.Map<String, String> body) {
        return ApiResponse.ok(reservationService.supplement(
                UserContext.requireUserId(), id, body == null ? null : body.get("purpose")));
    }

    @GetMapping("/{id}")
    public ApiResponse<ReservationVO> detail(@PathVariable String id) {
        return ApiResponse.ok(reservationService.detail(UserContext.requireUserId(), id));
    }

    /**
     * 本人取消预约。
     *
     * <p>仅待确认/预约成功可取消，且须距开始至少 5 小时；
     * 不足 5 小时返回 CANCELLATION_CUTOFF 并提示联系负责人。</p>
     */
    @PostMapping("/{id}/cancel")
    public ApiResponse<ReservationVO> cancel(@PathVariable String id) {
        return ApiResponse.ok(reservationService.cancel(UserContext.requireUserId(), id));
    }
}

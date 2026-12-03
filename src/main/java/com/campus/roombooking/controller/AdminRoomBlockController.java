package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.ReasonDTO;
import com.campus.roombooking.dto.RoomBlockDTO;
import com.campus.roombooking.vo.RoomBlockPreviewVO;
import com.campus.roombooking.vo.RoomBlockVO;
import com.campus.roombooking.service.RoomBlockService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会议室停用管理（负责人视角）。
 *
 * <p>流程固定为「先预览 → 带版本号创建 → 可提前解除」，
 * 预览与创建之间若预约情况变化，创建会被拒绝并要求重新预览。</p>
 */
@RestController
@RequestMapping("/api/admin/room-blocks")
public class AdminRoomBlockController {

    private final RoomBlockService roomBlockService;

    public AdminRoomBlockController(RoomBlockService roomBlockService) {
        this.roomBlockService = roomBlockService;
    }

    /**
     * 预览停用影响。
     *
     * <p>入参 roomId、startDate、endDate、start、end、reason；
     * 返回会被取消的有效预约列表与 previewVersion。
     * 时段须落在 08:00—22:00 内且结束时间晚于当前时间；与已有停用重叠返回 CONFLICT。</p>
     */
    @PostMapping("/preview")
    public ApiResponse<RoomBlockPreviewVO> preview(@RequestBody RoomBlockDTO request) {
        return ApiResponse.ok(roomBlockService.preview(UserContext.requireUserId(), request));
    }

    /**
     * 创建停用安排。
     *
     * <p>须回传预览得到的 previewVersion 与 8—100 字的 requestId。
     * 同一事务内完成：写入停用记录 → 取消区间内有效预约 → 逐条推送通知 → 记审计。
     * 同一 requestId 重复提交返回原记录（replayed=true）。</p>
     */
    @PostMapping
    public ApiResponse<RoomBlockVO> create(@RequestBody RoomBlockDTO request) {
        return ApiResponse.ok(roomBlockService.create(UserContext.requireUserId(), request));
    }

    /**
     * 提前解除停用。
     *
     * <p>恢复原因 1—200 字必填。解除后会议室立即可预约，
     * 但此前被取消的预约不会自动恢复，需要本人重新提交。</p>
     */
    @PostMapping("/{id}/release")
    public ApiResponse<RoomBlockVO> release(@PathVariable String id, @RequestBody ReasonDTO request) {
        return ApiResponse.ok(roomBlockService.release(UserContext.requireUserId(), id, request.getReason()));
    }
}

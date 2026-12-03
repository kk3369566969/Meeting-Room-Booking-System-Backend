package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.dto.RoomSaveDTO;
import com.campus.roombooking.vo.AdminRoomsVO;
import com.campus.roombooking.vo.RoomDeleteVO;
import com.campus.roombooking.vo.RoomVO;
import com.campus.roombooking.service.RoomService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会议室管理（负责人视角）。
 */
@RestController
@RequestMapping("/api/admin/rooms")
public class AdminRoomController {

    private final RoomService roomService;

    public AdminRoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    /**
     * 会议室总览。
     *
     * <p>返回服务器时间、可预约窗口、所有会议室资料，以及每个房间的停用/解除记录
     * （含操作人、可解除标记）。</p>
     */
    @GetMapping
    public ApiResponse<AdminRoomsVO> rooms() {
        return ApiResponse.ok(roomService.adminRooms(UserContext.requireUserId()));
    }

    /**
     * 新增会议室。
     *
     * <p>编号与名称都不能与已有记录重复；容量为 1—10000 的整数；
     * photo 可以是内置路径（≤500字）或小程序选图后提交的 base64 数据地址（解码后 ≤600KB）。</p>
     */
    @PostMapping
    public ApiResponse<RoomVO> create(@RequestBody RoomSaveDTO request) {
        return ApiResponse.ok(roomService.create(UserContext.requireUserId(), request));
    }

    /**
     * 修改会议室资料。
     *
     * <p>名称不可重复；容量不能小于该会议室已有有效预约的预计人数，否则返回 CAPACITY。</p>
     */
    @PutMapping("/{roomId}")
    public ApiResponse<RoomVO> update(@PathVariable String roomId, @RequestBody RoomSaveDTO request) {
        return ApiResponse.ok(roomService.update(UserContext.requireUserId(), roomId, request));
    }

    /**
     * 删除会议室。
     *
     * <p>只能删除既没有预约、也没有停用记录的会议室，否则返回 ROOM_IN_USE。</p>
     */
    @DeleteMapping("/{roomId}")
    public ApiResponse<RoomDeleteVO> delete(@PathVariable String roomId) {
        roomService.delete(UserContext.requireUserId(), roomId);
        return ApiResponse.ok(new RoomDeleteVO(roomId, true));
    }
}

package com.campus.roombooking.vo;

import lombok.Data;

import java.util.List;

/**
 * 管理员会议室总览：房间资料 + 各自的停用/解除记录。
 */
@Data
public class AdminRoomsVO {

    private long serverNow;
    private BookingWindowVO bookingWindow;
    private List<RoomVO> rooms;
}

package com.campus.roombooking.service;

import com.campus.roombooking.dto.RoomSaveDTO;
import com.campus.roombooking.vo.AdminRoomsVO;
import com.campus.roombooking.vo.RoomVO;
import com.campus.roombooking.entity.Room;

import java.util.List;

/**
 * 会议室资料与日程占用。
 *
 * <p>对外只返回脱敏占用条（起止 + 标签），不暴露预约人、用途或待确认/成功的区别。</p>
 */
public interface RoomService {

    /** 当天全部会议室（含占用条），需已完成身份核验。 */
    List<RoomVO> listForDate(String userId, String date);

    /** 指定会议室当天详情，需已完成身份核验。 */
    RoomVO detailForDate(String userId, String roomId, String date);

    /** 管理员总览：房间资料 + 停用/解除记录。 */
    AdminRoomsVO adminRooms(String adminId);

    /** 取房间实体（不存在报 404），供其它 service 复用。 */
    Room findRoom(String roomId);

    /** 实体转视图（不含 occupied / blocks）。 */
    RoomVO toVO(Room room);

    /** 新增会议室（编号/名称不可重复）。 */
    RoomVO create(String adminId, RoomSaveDTO request);

    /** 修改会议室资料（容量不能小于已有有效预约人数）。 */
    RoomVO update(String adminId, String roomId, RoomSaveDTO request);

    /** 删除无预约、无停用记录的会议室。 */
    void delete(String adminId, String roomId);
}

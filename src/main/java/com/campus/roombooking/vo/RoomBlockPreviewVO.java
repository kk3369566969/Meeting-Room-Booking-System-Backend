package com.campus.roombooking.vo;

import lombok.Data;

import java.util.List;

/**
 * 停用预览结果：受影响的有效预约 + 版本号。
 * 创建停用时必须回传同一个 previewVersion，预约情况变化后会被要求重新预览。
 */
@Data
public class RoomBlockPreviewVO {

    private String previewVersion;
    private String roomId;
    private String startDate;
    private String endDate;
    private String start;
    private String end;
    private Long startAt;
    private Long endAt;
    private String reason;
    private List<ReservationVO> affected;
}

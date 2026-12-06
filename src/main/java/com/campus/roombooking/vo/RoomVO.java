package com.campus.roombooking.vo;

import lombok.Data;

import java.util.List;

/**
 * 会议室视图。
 *
 * <p>对普通师生返回 {@code occupied}（当天占用条，已脱敏）；
 * 对管理员返回 {@code blocks}（停用/解除记录）。两者互斥，为 null 时不序列化。</p>
 */
@Data
public class RoomVO {

    private String id;
    private String number;
    private Integer capacity;
    private String location;
    private String equipment;
    /** 开放时间文案。 */
    private String open;
    private String photo;
    private String photoNote;
    private String settingsVersion;

    /** 签到定位基准点（GCJ-02），null 表示该房间不做距离校验。 */
    private Double latitude;
    private Double longitude;

    private List<OccupiedSlotVO> occupied;
    private List<RoomBlockVO> blocks;
}

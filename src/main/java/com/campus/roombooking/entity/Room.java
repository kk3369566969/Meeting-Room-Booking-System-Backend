package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 会议室表 rooms。主键直接使用房间编号（如 7060）。
 */
@Data
@TableName("rooms")
public class Room {

    @TableId(type = IdType.INPUT)
    private String id;

    /** 会议室名称/编号，如 7060。 */
    private String number;

    /** 容量；null 表示未限定。 */
    private Integer capacity;

    private String location;

    private String equipment;

    /** 开放时间文案，如 08:00—22:00。 */
    @TableField("open_time")
    private String openTime;

    /** 内置路径或 data:image base64 数据地址，故为 MEDIUMTEXT。 */
    private String photo;

    private String photoNote;

    /** 资料版本，管理员每次改动都会刷新。 */
    private String settingsVersion;

    /** 签到定位基准点纬度（GCJ-02）。为 null 时该房间不做距离校验。 */
    private Double latitude;

    /** 签到定位基准点经度（GCJ-02）。 */
    private Double longitude;
}

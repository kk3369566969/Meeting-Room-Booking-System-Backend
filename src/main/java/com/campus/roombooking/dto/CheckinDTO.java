package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 签到入参。
 *
 * <p>照片和定位都必填：只拍照能伪造，只定位能远程代签，
 * 两者同时满足才算「人到现场」。</p>
 */
@Data
public class CheckinDTO {

    /** 现场照片 data URL，形如 {@code data:image/jpeg;base64,...}。 */
    private String photo;

    /** 纬度，坐标系必须是 GCJ-02（微信 wx.getLocation type=gcj02 的返回值）。 */
    private Double latitude;

    /** 经度，坐标系必须是 GCJ-02。 */
    private Double longitude;
}

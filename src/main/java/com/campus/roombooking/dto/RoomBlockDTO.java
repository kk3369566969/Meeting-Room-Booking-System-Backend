package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 会议室停用入参：预览与创建共用，创建时额外带 previewVersion 与 requestId。
 */
@Data
public class RoomBlockDTO {

    private String roomId;
    private String startDate;
    private String endDate;
    private String start;
    private String end;
    private String reason;
    /** 预览返回的版本号，创建时必填且必须与最新预览一致。 */
    private String previewVersion;
    /** 创建请求标识（8—100 字），用于幂等。 */
    private String requestId;
}

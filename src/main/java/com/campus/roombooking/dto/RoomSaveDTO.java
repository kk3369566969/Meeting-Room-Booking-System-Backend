package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 会议室新增/修改入参（id、number、capacity、location、equipment 必填）。
 */
@Data
public class RoomSaveDTO {

    /** 仅新增时使用；缺省取 number。 */
    private String id;
    private String number;
    private Integer capacity;
    private String location;
    private String equipment;
    /** 缺省 08:00—22:00。 */
    private String open;
    /** 内置路径（≤500字）或 data:image base64（解码后 ≤600KB）。 */
    private String photo;
    private String photoNote;
}

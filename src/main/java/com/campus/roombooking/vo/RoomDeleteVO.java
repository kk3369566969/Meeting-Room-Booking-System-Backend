package com.campus.roombooking.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 删除会议室结果：返回被删除的编号，便于前端提示与刷新。
 */
@Data
@AllArgsConstructor
public class RoomDeleteVO {

    private String id;
    private boolean deleted;
}

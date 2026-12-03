package com.campus.roombooking.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 日程占用条：只有起止时间与标签，不含预约人信息，公开日程不泄露隐私。
 */
@Data
@AllArgsConstructor
public class OccupiedSlotVO {

    private String start;
    private String end;
    /** 「已占用」或「停用」。 */
    private String label;
}

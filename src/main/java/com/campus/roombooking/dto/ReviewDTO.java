package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 审核入参（身份核验、预约审核共用）。
 * decision/action 只有 approve / reject / assign / supplement；reject、supplement 时 reason 必填。
 */
@Data
public class ReviewDTO {

    /** 兼容旧字段：approve / reject。未传 action 时按它处理。 */
    private String decision;
    /** 新动作：approve / reject / assign / supplement。 */
    private String action;
    /** assign 时指定分配的房间。 */
    private String roomId;
    private String reason;
}

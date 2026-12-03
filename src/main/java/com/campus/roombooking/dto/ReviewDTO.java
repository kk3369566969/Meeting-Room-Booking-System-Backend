package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 审核入参（身份核验、预约审核共用）。
 * decision 只有 approve / reject；reject 时 reason 必填。
 */
@Data
public class ReviewDTO {

    private String decision;
    private String reason;
}

package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 提交反馈入参。requestId 用于幂等：同键同内容返回原记录，同键异内容报 IDEMPOTENCY_MISMATCH。
 */
@Data
public class FeedbackSubmitDTO {

    /** usage / reservation / suggestion / other。 */
    private String category;
    private String content;
    private String requestId;
}

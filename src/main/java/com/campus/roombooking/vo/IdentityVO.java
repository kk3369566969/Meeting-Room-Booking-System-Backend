package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 身份核验申请视图。
 */
@Data
public class IdentityVO {

    private String id;
    private String userId;
    private IdentityProfileVO profile;
    private String status;
    private Long submittedAt;
    private String reviewedBy;
    private Long reviewedAt;
    private String reason;
}

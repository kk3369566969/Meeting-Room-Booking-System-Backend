package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 身份核验申请表 identity_reviews。
 * 提交时把资料快照写在这张表，通过后才回写 users，审核历史因此不会被人事变动覆盖。
 */
@Data
@TableName("identity_reviews")
public class IdentityReview {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    private String profileName;

    private String profileStudentNo;

    /** student / teacher。 */
    private String profileIdentityType;

    private String profilePhone;

    /** pending / approved / rejected。 */
    private String status;

    private Long submittedAt;

    private String reviewedBy;

    private Long reviewedAt;

    private String reason;
}

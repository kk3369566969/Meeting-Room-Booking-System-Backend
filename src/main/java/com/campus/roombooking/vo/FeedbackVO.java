package com.campus.roombooking.vo;

import lombok.Data;

/**
 * 反馈视图。管理员视角会额外带 applicantName / repliedBy。
 */
@Data
public class FeedbackVO {

    private String id;
    private String category;
    private String categoryText;
    private String content;
    private String status;
    private String statusText;
    private String reply;
    private Long createdAt;
    private Long repliedAt;

    /** 仅管理员列表返回。 */
    private String applicantName;
    private String repliedBy;
    /** 幂等重放标记。 */
    private Boolean replayed;
}

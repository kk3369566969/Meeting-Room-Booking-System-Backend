package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户反馈表 feedback。
 * (user_id, request_id) 唯一，配合 fingerprint 实现提交幂等；status 只有 pending / replied。
 */
@Data
@TableName("feedback")
public class Feedback {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    /** usage / reservation / suggestion / other。 */
    private String category;

    private String content;

    private String requestId;

    private String fingerprint;

    private String status;

    private String reply;

    private String repliedBy;

    private Long repliedAt;

    private Long createdAt;
}

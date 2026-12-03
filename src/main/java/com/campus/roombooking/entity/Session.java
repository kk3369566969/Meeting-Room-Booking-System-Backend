package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 登录会话表 sessions。
 * 只存令牌的 SHA-256 摘要，即使库被读走也无法直接冒用令牌。
 */
@Data
@TableName("sessions")
public class Session {

    /** 令牌摘要（64 位十六进制）。 */
    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    private Long expiresAt;
}

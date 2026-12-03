package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 幂等表 idempotency。
 *
 * <p>请求键按「用户 + 客户端 requestId」二次哈希后作为主键，重复提交直接命中原记录；
 * fingerprint 用于识别「同一请求标识、不同内容」的误用。</p>
 */
@Data
@TableName("idempotency")
public class IdempotencyRecord {

    @TableId(type = IdType.INPUT)
    private String id;

    private String userId;

    private String fingerprint;

    private String reservationId;

    private Long createdAt;
}

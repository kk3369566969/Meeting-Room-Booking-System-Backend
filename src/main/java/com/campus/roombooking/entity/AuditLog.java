package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 审计日志表 audit_logs。所有写操作都落一条，便于追责与问题复盘。
 */
@Data
@TableName("audit_logs")
public class AuditLog {

    @TableId(type = IdType.INPUT)
    private String id;

    private String actorId;

    private String objectId;

    /** 如 reservation.create、room.block.create。 */
    private String operation;

    private String detail;

    private Long at;
}

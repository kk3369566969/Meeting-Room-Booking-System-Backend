package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 管理员授权表 admin_grants。存在记录即为负责人，与身份核验状态无关。
 */
@Data
@TableName("admin_grants")
public class AdminGrant {

    @TableId(value = "user_id", type = IdType.INPUT)
    private String userId;

    /** 授权来源，如 local-demo-seed。 */
    private String source;

    private Long createdAt;
}

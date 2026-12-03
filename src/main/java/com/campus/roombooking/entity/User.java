package com.campus.roombooking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户表 users。
 *
 * <p>verification：unsubmitted / pending / approved / rejected，表达身份核验进度；
 * 是否管理员不看这张表，而看 {@link AdminGrant}，两者解耦。</p>
 */
@Data
@TableName("users")
public class User {

    @TableId(type = IdType.INPUT)
    private String id;

    /** 仅本地演示账号使用；云端登录以微信 openid 为准。 */
    private String password;

    private String name;

    private String studentNo;

    /** student / teacher。 */
    private String identityType;

    private String verification;

    private String phone;

    /** base64 数据地址，长度可达 64KB 级，故用 TEXT。 */
    private String avatarUrl;

    private Long avatarUpdatedAt;
}

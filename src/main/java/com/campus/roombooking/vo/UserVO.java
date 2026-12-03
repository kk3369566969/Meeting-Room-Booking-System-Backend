package com.campus.roombooking.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 用户公开视图：绝不包含密码。
 */
@Data
public class UserVO {

    private String id;
    private String name;
    private String studentNo;
    private String identityType;
    private String verification;
    private String phone;
    private String avatarUrl;
    private Long avatarUpdatedAt;
    /** 是否负责人（来源 admin_grants，与身份核验无关）。 */
    @JsonProperty("isAdmin")
    private boolean isAdmin;
}

package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 身份核验提交入参。归属只取登录会话，不接受客户端指定 userId。
 */
@Data
public class IdentitySubmitDTO {

    private String name;
    private String studentNo;
    /** student / teacher。 */
    private String identityType;
    private String phone;
}

package com.campus.roombooking.dto;

import lombok.Data;

/**
 * 本地开发登录入参（仅在 booking.dev-login=true 时可用）。
 */
@Data
public class LoginDTO {

    /** 账号，对应 users.id，如 demo-student。 */
    private String account;

    /** 密码；演示账号可省略，生产环境必须校验。 */
    private String password;
}

package com.campus.roombooking.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 登录结果：令牌 + 运行模式说明。
 */
@Data
@AllArgsConstructor
public class LoginVO {

    private String token;
    private String mode;
    private String database;
}

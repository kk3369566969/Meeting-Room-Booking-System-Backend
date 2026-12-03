package com.campus.roombooking.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 错误体：code 供前端分支判断，message 直接展示给用户。
 */
@Data
@AllArgsConstructor
public class ApiError {

    private String code;
    private String message;
}

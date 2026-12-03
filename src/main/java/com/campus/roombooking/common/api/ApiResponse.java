package com.campus.roombooking.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 统一响应体。
 *
 * <p>保持与原有前端约定一致的形状：成功 {@code {ok:true,data:...}}，
 * 失败 {@code {ok:false,error:{code,message}}}，小程序端无需改动即可对接。</p>
 */
@Data
@AllArgsConstructor
public class ApiResponse<T> {

    private boolean ok;
    private T data;
    private ApiError error;

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static <T> ApiResponse<T> ok() {
        return new ApiResponse<>(true, null, null);
    }

    public static <T> ApiResponse<T> fail(String code, String message) {
        return new ApiResponse<>(false, null, new ApiError(code, message));
    }
}

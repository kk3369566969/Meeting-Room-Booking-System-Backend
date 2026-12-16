package com.campus.roombooking.common.exception;

import com.campus.roombooking.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;

/**
 * 全局异常出口：把异常收敛成统一响应体，避免每个 controller 写 try/catch。
 *
 * <p>日志分级：业务拒绝（4xx）记 WARN 且不带堆栈，便于按错误码统计；
 * 其中 401 属于会话过期的高频正常事件，降到 DEBUG 以免刷屏；
 * 只有未预期异常才记 ERROR 并附堆栈。任何情况下都不把堆栈返回给客户端。</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e, HttpServletRequest request) {
        if (e.getStatus() == HttpStatus.UNAUTHORIZED.value()) {
            log.debug("鉴权失败 {} {} -> {} {}", request.getMethod(), request.getRequestURI(),
                    e.getCode(), e.getMessage());
        } else {
            log.warn("业务拒绝 {} {} -> {} {}", request.getMethod(), request.getRequestURI(),
                    e.getCode(), e.getMessage());
        }
        return ResponseEntity.status(e.getStatus()).body(ApiResponse.fail(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadBody(Exception e, HttpServletRequest request) {
        log.warn("参数格式错误 {} {} -> {}: {}", request.getMethod(), request.getRequestURI(),
                e.getClass().getSimpleName(), e.getMessage());
        return ResponseEntity.badRequest().body(ApiResponse.fail("VALIDATION", "请求参数格式不正确"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException e) {
        log.debug("接口不存在 {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.fail("NOT_FOUND", "接口不存在"));
    }

    /**
     * 数据库死锁 / 锁等待 / 唯一键竞争：并发下的正常事件，不是服务器故障。
     * 对客户端表现为 409 可重试冲突，避免用户看到「服务异常」。
     */
    @ExceptionHandler({ConcurrencyFailureException.class, DuplicateKeyException.class})
    public ResponseEntity<ApiResponse<Void>> handleConcurrency(Exception e, HttpServletRequest request) {
        log.warn("并发冲突 {} {} -> {}", request.getMethod(), request.getRequestURI(), e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.fail("CONFLICT", "系统繁忙，可能有其他请求同时在处理，请稍后重试"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e, HttpServletRequest request) {
        log.error("接口内部错误 {} {}", request.getMethod(), request.getRequestURI(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail("INTERNAL", "服务异常，请稍后重试"));
    }
}

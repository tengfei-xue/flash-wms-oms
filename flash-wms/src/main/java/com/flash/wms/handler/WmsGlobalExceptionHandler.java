package com.flash.wms.handler;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.Result;
import com.flash.common.core.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * WMS 全局异常收口：统一返回 HTTP 200 + {@link Result} JSON，
 * 确保 OMS Feign 侧 {@code ObjectMapper} 可稳定解析业务码（如 1001 库存不足）。
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Slf4j
@RestControllerAdvice
public class WmsGlobalExceptionHandler {

    /**
     * 预期内业务阻断：库存不足、状态不允许等，原样透传业务码
     */
    @ExceptionHandler(BusinessException.class)
    public Result<Void> handleBusinessException(BusinessException e) {
        log.warn("业务异常: code={}, msg={}", e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public Result<Void> handleValidationException(Exception e) {
        String message = ResultCode.BAD_REQUEST.getMessage();
        if (e instanceof MethodArgumentNotValidException manv) {
            FieldError fieldError = manv.getBindingResult().getFieldError();
            if (fieldError != null && fieldError.getDefaultMessage() != null) {
                message = fieldError.getDefaultMessage();
            }
        }
        if (e instanceof BindException bind) {
            FieldError fieldError = bind.getBindingResult().getFieldError();
            if (fieldError != null && fieldError.getDefaultMessage() != null) {
                message = fieldError.getDefaultMessage();
            }
        }
        return Result.error(ResultCode.BAD_REQUEST.getCode(), message);
    }

    /**
     * 基础设施超时/不可用：仍返回 Result JSON（非裸 5xx），
     * 若 OMS Feign 客户端已超时则走 INTERFACE_OUTER_INVOKE_UNKNOWN；若响应到达则按 500 业务失败处理。
     */
    @ExceptionHandler({
            TimeoutException.class,
            SocketTimeoutException.class,
            QueryTimeoutException.class,
            RedisConnectionFailureException.class,
            RedisSystemException.class
    })
    public Result<Void> handleInfrastructureTimeout(Exception e) {
        log.error("基础设施超时或不可用", e);
        return Result.error(ResultCode.INTERNAL_ERROR.getCode(), "库存服务繁忙，请稍后重试");
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        log.error("系统异常", e);
        return Result.error(ResultCode.INTERNAL_ERROR);
    }
}

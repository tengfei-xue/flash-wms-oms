package com.flash.common.core.exception;

import com.flash.common.core.result.ResultCode;
import lombok.Getter;

/**
 * 统一核心业务异常
 * <p>
 * 工业级防御性编程规约：所有的预期内业务阻断（如库存不足、状态不允许扭转、权限不足）必须抛出此异常。
 * 严禁向前端抛出 SQLException 或 NPE，防止系统底层实现细节泄露。
 * 性能优化：在高并发的即时零售场景（如抢单、大促），传统的 Exception 实例化会调用 {@link Throwable#fillInStackTrace()}，
 * 这会进行昂贵的线程栈快照抓取。由于业务异常的调用链路往往是明确的，抓取无意义的框架深层栈属于极大的性能浪费。
 * 故本异常重写了 fillInStackTrace 方法，裁剪了堆栈追踪，实现近乎 O(1) 的异常抛出性能。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Getter
public class BusinessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 业务状态码
     */
    private final int code;

    /**
     * 基础构造：默认使用 HTTP 500 代表未预期的内部错误
     *
     * @param message 错误信息
     */
    public BusinessException(String message) {
        super(message);
        this.code = ResultCode.INTERNAL_SERVER_ERROR.getCode();
    }

    /**
     * 指定状态码构造：用于抛出特定的业务拒绝理由
     *
     * @param code    错误状态码
     * @param message 错误信息
     */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 枚举构造：基于统一错误字典
     *
     * @param resultCode 预定义的状态码枚举
     */
    public BusinessException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.code = resultCode.getCode();
    }

    /**
     * 【高并发性能优化核心】
     * 覆写此方法，直接返回 this，跳过 JDK 默认的爬栈操作。
     * 业务异常主要是为了传递错误码和消息，给前端进行控制流流转，不需要打印长达几百行的堆栈。
     *
     * @return 当前异常实例
     */
    @Override
    public Throwable fillInStackTrace() {
        return this;
    }
}

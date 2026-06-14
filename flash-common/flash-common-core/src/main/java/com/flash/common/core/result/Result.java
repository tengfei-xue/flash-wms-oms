package com.flash.common.core.result;

import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

/**
 * 统一业务响应包装器
 * <p>
 * 所有的 HTTP REST API 都必须通过此类进行包装后返回给客户端，绝不允许直接返回裸对象。
 * 这保证了跨团队协作时，前端处理响应的一致性（Code = 200 为成功，其余为明确的异常）。
 * </p>
 *
 * @param <T> 业务数据泛型
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 业务状态码
     */
    private int code;

    /**
     * 响应提示信息
     */
    private String message;

    /**
     * 具体的业务负载数据
     */
    private T data;

    /**
     * 业务时间戳（用于前端对齐状态，防重放辅助）
     */
    private long timestamp;

    /**
     * 全参私有构造，强制使用静态工厂方法
     *
     * @param code    状态码
     * @param message 提示信息
     * @param data    数据
     */
    private Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.timestamp = System.currentTimeMillis();
    }

    /**
     * 成功：无数据返回
     *
     * @param <T> 泛型
     * @return 统一响应
     */
    public static <T> Result<T> success() {
        return new Result<>(ResultCode.SUCCESS.getCode(), ResultCode.SUCCESS.getMessage(), null);
    }

    /**
     * 成功：带业务数据
     *
     * @param data 业务数据
     * @param <T>  泛型
     * @return 统一响应
     */
    public static <T> Result<T> success(T data) {
        return new Result<>(ResultCode.SUCCESS.getCode(), ResultCode.SUCCESS.getMessage(), data);
    }

    /**
     * 成功：带自定义消息和业务数据
     *
     * @param data    业务数据
     * @param message 自定义消息
     * @param <T>     泛型
     * @return 统一响应
     */
    public static <T> Result<T> success(T data, String message) {
        return new Result<>(ResultCode.SUCCESS.getCode(), message, data);
    }

    /**
     * 失败：使用统一错误枚举
     *
     * @param resultCode 错误枚举
     * @param <T>        泛型
     * @return 统一响应
     */
    public static <T> Result<T> error(ResultCode resultCode) {
        return new Result<>(resultCode.getCode(), resultCode.getMessage(), null);
    }

    /**
     * 失败：指定错误码和信息（通常用于 BusinessException 的转换）
     *
     * @param code    错误码
     * @param message 错误信息
     * @param <T>     泛型
     * @return 统一响应
     */
    public static <T> Result<T> error(int code, String message) {
        return new Result<>(code, message, null);
    }


    /**
     * 判断当前响应是否代表业务成功
     *
     * @return true 如果 code 为 200
     */
    public boolean isSuccess() {
        return this.code == ResultCode.SUCCESS.getCode();
    }
}

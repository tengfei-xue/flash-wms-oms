package com.flash.oms.client;

/**
 * WMS 调用超时或网络中断，属于“结果未知”异常。
 */
public class WmsTimeoutException extends WmsException {

    public WmsTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}


package com.flash.oms.client;

/**
 * WMS 未知异常（非业务失败、非超时）。
 */
public class WmsUnknownException extends WmsException {

    public WmsUnknownException(String message, Throwable cause) {
        super(message, cause);
    }
}


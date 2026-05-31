package com.flash.oms.client;

/**
 * WMS 调用异常基类。
 */
public class WmsException extends RuntimeException {

    public WmsException(String message) {
        super(message);
    }

    public WmsException(String message, Throwable cause) {
        super(message, cause);
    }
}


package com.flash.oms.client;

/**
 * WMS 明确返回的业务失败（例如库存不足）。
 */
public class WmsBusinessException extends WmsException {

    private final Integer code;

    public WmsBusinessException(Integer code, String message) {
        super(message);
        this.code = code;
    }

    public Integer getCode() {
        return code;
    }
}


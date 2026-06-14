package com.flash.oms.service.support;

import com.flash.common.core.exception.BusinessException;
import com.flash.common.core.result.ResultCode;

import java.math.BigDecimal;

/**
 * 中国大陆境内收货坐标合法性校验（WGS-84 / GCJ-02 均适用值域）。
 */
public final class DeliveryGeoValidator {

    private static final BigDecimal LNG_MIN = new BigDecimal("73");
    private static final BigDecimal LNG_MAX = new BigDecimal("135");
    private static final BigDecimal LAT_MIN = new BigDecimal("4");
    private static final BigDecimal LAT_MAX = new BigDecimal("53");

    private DeliveryGeoValidator() {
    }

    public static void validate(BigDecimal lng, BigDecimal lat) {
        if (lng == null || lat == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(), "地理信息经纬度不能为空");
        }
        if (isNearZero(lng) && isNearZero(lat)) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "收货坐标非法(0,0)，拒绝落库，请渠道补全真实经纬度");
        }
        if (lng.compareTo(LNG_MIN) < 0 || lng.compareTo(LNG_MAX) > 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "经度超出中国大陆合法范围(73~135): " + lng);
        }
        if (lat.compareTo(LAT_MIN) < 0 || lat.compareTo(LAT_MAX) > 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST.getCode(),
                    "纬度超出中国大陆合法范围(4~53): " + lat);
        }
    }

    private static boolean isNearZero(BigDecimal value) {
        return value.abs().compareTo(new BigDecimal("0.000001")) <= 0;
    }
}

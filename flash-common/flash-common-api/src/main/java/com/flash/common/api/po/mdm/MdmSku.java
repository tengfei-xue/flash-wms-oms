package com.flash.common.api.po.mdm;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.flash.common.core.data.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * SKU 商品主数据模型
 * <p>
 * 映射数据库表 mdm_sku。商品的最细颗粒度物理存货单位。
 * 包含商品的编码、名称、保质期及销售参考价等信息。
 * 由于 SKU 的基础信息一般由采销或运营在后台编辑，并非高频并发写入场景，继承基础的 BaseEntity。
 * </p>
 *
 * @author 薛腾飞
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mdm_sku")
public class MdmSku extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * SKU 编码
     * <p>系统全局唯一标识，业务对外及 Redis 缓存等常用 Key 均基于此编码</p>
     */
    private String skuCode;

    /**
     * 商品名称
     */
    private String skuName;

    /**
     * 类目编码
     * <p>归属的商品类目体系标识（如 FRESH_VEG）</p>
     */
    private String categoryCode;

    /**
     * 基础计量单位
     * <p>例如：份、盒、公斤</p>
     */
    private String unit;

    /**
     * 保质期天数
     */
    private Integer shelfLifeDays;

    /**
     * 是否为生鲜产品
     * <p>1：是，0：否。生鲜产品在仓储和运输中具有更严格的温度和时效要求</p>
     */
    private Integer isFresh;

    /**
     * 商品条码
     * <p>对应商品实物的 UPC / EAN 等通用条码，供 WMS 扫码核验或门店扫码使用</p>
     */
    private String barCode;

    /**
     * 参考售价
     * <p>建议的零售价格，实际成交价格可能受渠道和优惠影响</p>
     */
    private BigDecimal salePrice;

    /**
     * 状态
     * <p>1：上架，0：下架。下架商品在前端不可见，且不允许下单</p>
     */
    private Integer status;
}

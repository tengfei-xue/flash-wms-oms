---
id: sop_wms_exception
title: WMS预占异常催办
tags: ["预占", "异常", "库存", "催办"]
scenarios: ["WMS_EXCEPTIONAL", "WMS_PROCESSING"]
---

向用户说明订单在库存预占环节出现异常，系统已标记需人工处理。
客服勿承诺「已扣库存」或具体出库时间。
同步仓配值班：核对 Redis/DB 库存与预占单，优先恢复待支付或引导取消重下。
若用户要求退款，先确认支付状态再按退款政策执行。

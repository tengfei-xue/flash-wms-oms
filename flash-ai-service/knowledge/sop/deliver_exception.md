---
id: sop_deliver_exception
title: 出库配送异常催办
tags: ["出库", "异常", "配送", "催办"]
scenarios: ["DELIVER_EXCEPTIONAL", "DELIVER_PROCESSING"]
---

向用户说明订单在出库/交接骑手环节异常，站点正在复核。
可安抚预计跟进时效（如 30 分钟内回电），避免承诺固定到达时刻。
内部：核对 WMS confirm 幂等结果与骑手运单；必要时转 DELIVERING 或取消并释放库存。
涉及冷链/生鲜时优先升级值班长。

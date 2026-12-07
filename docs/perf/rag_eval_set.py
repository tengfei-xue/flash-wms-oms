"""
RAG 检索质量离线评测集。

每条样本包含：
  query       —— 用户投诉原文（贴近真实客服场景）
  order_status—— 订单状态（检索器会按 scenarios 过滤）
  relevant    —— 该 query 的正确答案 SOP id 集合（可多个，命中任一即算召回）

设计原则：
  1. 覆盖全部 11 篇 SOP，避免只测易命中的
  2. 包含「表面对应但语义不同」的干扰样本（如同一关键词对应不同场景）
  3. 包含依赖状态的样本（同 query 不同状态应召回不同 SOP）
  4. 包含知识库外样本（负面样本，正确行为是返回空而非硬塞）
"""

EVAL_SET: list[dict] = [
    # ---------- 天气延迟 ----------
    {
        "query": "下暴雨骑手说送不了，订单一直没动，什么时候能到",
        "order_status": "DELIVERING",
        "relevant": {"sop_weather_delay", "sop_rider_shortage"},
    },
    {
        "query": "台风天配送延迟了，这个我能理解，但希望能提前通知",
        "order_status": "WAITING_RIDER",
        "relevant": {"sop_weather_delay"},
    },
    # ---------- 改地址 ----------
    {
        "query": "我地址填错了，能不能改一下配送地址",
        "order_status": "DELIVERING",
        "relevant": {"sop_address_change"},
    },
    {
        "query": "骑手联系不上我，我需要换一个收货地点",
        "order_status": "PACKED",
        "relevant": {"sop_address_change"},
    },
    # ---------- 骑手运力 ----------
    {
        "query": "订单等了两个小时还没有骑手接单",
        "order_status": "WAITING_RIDER",
        "relevant": {"sop_rider_shortage"},
    },
    {
        "query": "一直显示等待骑手，附近是不是没人送了",
        "order_status": "WAITING_RIDER",
        "relevant": {"sop_rider_shortage"},
    },
    # ---------- 仓爆仓 ----------
    {
        "query": "订单一直显示拣货中，一整天都没有动过",
        "order_status": "PICKING",
        "relevant": {"sop_warehouse_overflow"},
    },
    {
        "query": "仓库是不是爆仓了，我的单子排队排了好久",
        "order_status": "ALLOCATING",
        "relevant": {"sop_warehouse_overflow"},
    },
    # ---------- 缺货 ----------
    {
        "query": "我买的商品缺货了，能不能换个别的",
        "order_status": "PICKING",
        "relevant": {"sop_out_of_stock"},
    },
    {
        "query": "商品显示无货，钱已经付了怎么办",
        "order_status": "ALLOCATING",
        "relevant": {"sop_out_of_stock"},
    },
    # ---------- 退款 ----------
    {
        "query": "配送超时这么久，能不能给点补偿或者优惠券",
        "order_status": "SIGNED",
        "relevant": {"sop_refund_policy"},
    },
    # ---------- 取消 ----------
    {
        "query": "我刚付款想取消订单，能退款吗",
        "order_status": "PAID",
        "relevant": {"sop_cancel_paid"},
    },
    {
        "query": "还没发货我要取消，钱怎么退回来",
        "order_status": "ALLOCATING",
        "relevant": {"sop_cancel_paid"},
    },
    # ---------- 破损 ----------
    {
        "query": "收到的鸡蛋全碎了，要求退货",
        "order_status": "SIGNED",
        "relevant": {"sop_damaged_item"},
    },
    {
        "query": "商品破损了，而且少了一件",
        "order_status": "SIGNED",
        "relevant": {"sop_damaged_item"},
    },
    # ---------- 错发漏发 ----------
    {
        "query": "我下单的是牛奶，送来的是酸奶，发错货了",
        "order_status": "SIGNED",
        "relevant": {"sop_wrong_item"},
    },
    {
        "query": "订单漏发了一件商品，怎么补",
        "order_status": "DELIVERING",
        "relevant": {"sop_wrong_item"},
    },
    # ---------- 配送异常 ----------
    {
        "query": "订单显示出库配送异常，是不是丢了",
        "order_status": "DELIVER_EXCEPTIONAL",
        "relevant": {"sop_deliver_exception"},
    },
    # ---------- WMS 异常 ----------
    {
        "query": "订单卡在库存预占环节，一直没出库",
        "order_status": "WMS_EXCEPTIONAL",
        "relevant": {"sop_wms_exception"},
    },
    {
        "query": "系统提示预占异常，我的订单还能发货吗",
        "order_status": "WMS_EXCEPTIONAL",
        "relevant": {"sop_wms_exception"},
    },
    # ---------- 状态依赖对照（同 query 不同状态）----------
    {
        "query": "我想取消这个订单",
        "order_status": "PAID",
        "relevant": {"sop_cancel_paid"},
    },
    {
        "query": "我想取消这个订单",
        "order_status": "DELIVERING",
        "relevant": {"sop_cancel_paid", "sop_address_change"},
    },
    # ---------- 知识库外（负面样本，正确行为是不硬塞）----------
    {
        "query": "你们的会员积分怎么兑换",
        "order_status": "SIGNED",
        "relevant": set(),  # 无匹配 SOP，期望返回空
        "expect_empty": True,
    },
    {
        "query": "我想咨询一下发票怎么开",
        "order_status": "SIGNED",
        "relevant": set(),
        "expect_empty": True,
    },
]

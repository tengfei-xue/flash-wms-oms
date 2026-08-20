-- 预占失败补偿：回加 Redis 可用库存并清除预占幂等标记（非订单释放，不设 release 幂等键）
-- KEYS[1] = flash:stock:reserve:done:{orderNo}
-- KEYS[2..N+1] = flash:stock:{warehouseId}:{skuCode}
-- ARGV[1..N] = 回加数量
-- 返回值：0=补偿成功，-1=参数非法

-- 首先检查幂等标记
local n = #KEYS - 1
if n <= 0 or n ~= #ARGV then
    return -1
end
-- 清除幂等标记
redis.call('DEL', KEYS[1])

-- 遍历每个 SKU
for i = 1, n do
    -- 获取回加数量
    local qty = tonumber(ARGV[i])
    if qty == nil or qty < 1 then
        return -1
    end
    -- 回加 Redis 库存
    redis.call('INCRBY', KEYS[i + 1], qty)
end
return 0

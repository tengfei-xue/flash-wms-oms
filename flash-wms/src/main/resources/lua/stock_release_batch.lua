-- 批量回加可用库存（订单释放预占）：基于 orderNo 单据级绝对幂等
-- KEYS[1] = flash:stock:release:done:{orderNo}
-- KEYS[2..N+1] = flash:stock:{warehouseId}:{skuCode}
-- ARGV[1..N] = 回加数量
-- 返回值：0=首次成功，1=幂等重入成功，-1=参数非法

-- 首先检查幂等标记
local idempotentKey = KEYS[1]
if redis.call('EXISTS', idempotentKey) == 1 then
    return 1
end

-- 然后检查参数数量
local n = #KEYS - 1
if n <= 0 or n ~= #ARGV then
    return -1
end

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
redis.call('SET', idempotentKey, '1')
return 0

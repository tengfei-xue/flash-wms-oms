-- 释放失败补偿：扣回 Redis 可用库存并清除释放幂等标记（对称于预占补偿）
-- KEYS[1] = flash:stock:release:done:{orderNo}
-- KEYS[2..N+1] = flash:stock:{warehouseId}:{skuCode}
-- ARGV[1..N] = 扣回数量（与此前 INCRBY 对应）
-- 返回值：0=补偿成功，-1=参数非法

local n = #KEYS - 1
if n <= 0 or n ~= #ARGV then
    return -1
end

redis.call('DEL', KEYS[1])

for i = 1, n do
    local qty = tonumber(ARGV[i])
    if qty == nil or qty < 1 then
        return -1
    end
    redis.call('DECRBY', KEYS[i + 1], qty)
end
return 0

-- 批量预占可用库存：全成功或全不扣，基于 orderNo 单据级绝对幂等
-- KEYS[1] = flash:stock:reserve:done:{orderNo}
-- KEYS[2..N+1] = flash:stock:{warehouseId}:{skuCode}
-- ARGV[1..N] = 对应扣减数量（字符串）
-- 返回值：0=首次成功，1=幂等重入成功，-1=参数非法，-2=库存不足


-- 幂等标记
local idempotentKey = KEYS[1]
-- 如果幂等标记存在，则表示幂等重入，返回 1
if redis.call('EXISTS', idempotentKey) == 1 then
    return 1
end

-- 获取 SKU 数量
local n = #KEYS - 1
-- 如果 SKU 数量小于等于 0 或 SKU 数量不等于参数数量，则返回 -1
if n <= 0 or n ~= #ARGV then
    return -1
end
-- 遍历每个 SKU
for i = 1, n do
    -- 获取 Redis 库存
    local stock = tonumber(redis.call('GET', KEYS[i + 1]) or '0')
    -- 获取预占数量
    local qty = tonumber(ARGV[i])
    -- 如果预占数量小于 1，则返回 -1
    if qty == nil or qty < 1 then
        return -1
    end
    if stock < qty then
        return -2
    end
end

for i = 1, n do
    redis.call('DECRBY', KEYS[i + 1], ARGV[i])
end
redis.call('SET', idempotentKey, '1')
return 0

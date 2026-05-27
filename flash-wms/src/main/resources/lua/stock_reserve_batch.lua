-- 批量预占可用库存：全成功或全不扣
-- KEYS[1..N] = flash:stock:{warehouseId}:{skuCode}
-- ARGV[1..N] = 对应扣减数量（字符串）


-- 参数校验，KEYS和ARGV的长度必须相等且大于0
local n = #KEYS
if n == 0 or n ~= #ARGV then
    return -1
end
-- 第一遍：校验库存是否充足
for i = 1, n do
    local stock = tonumber(redis.call('GET', KEYS[i]) or '0')
    local qty = tonumber(ARGV[i])
    if qty == nil or qty < 1 then
        return -1
    end
    if stock < qty then
        return -1
    end
end
-- 第二遍：全部扣减
for i = 1, n do
    redis.call('DECRBY', KEYS[i], ARGV[i])
end
return 0

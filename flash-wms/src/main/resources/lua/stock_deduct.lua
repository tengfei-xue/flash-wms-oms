-- KEYS[1]=stockKey  ARGV[1]=quantity
local stock = tonumber(redis.call('GET', KEYS[1]) or '0') -- 获取当前库存
local qty = tonumber(ARGV[1]) -- 获取要扣减的数量
if stock < qty then -- 库存不足，返回 -1
    return -1
end
redis.call('DECRBY', KEYS[1], qty) -- 扣减库存
return stock - qty -- 返回剩余库存

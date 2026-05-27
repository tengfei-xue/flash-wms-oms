-- 批量回滚可用库存（释放预占时补偿 Redis）
-- KEYS[1..N] = stockKey
-- ARGV[1..N] = 回加数量

-- 检查KEYS和ARGV数量是否匹配
local n = #KEYS
if n == 0 or n ~= #ARGV then
    return -1
end

-- 数量合法性校验 + 批量回加
for i = 1, n do
    local qty = tonumber(ARGV[i])
    if qty == nil or qty < 1 then
        return -1
    end
    redis.call('INCRBY', KEYS[i], qty)
end
return 0

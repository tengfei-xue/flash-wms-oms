-- KEYS[1]=stockKey  ARGV[1]=quantity
local stock = tonumber(redis.call('GET', KEYS[1]) or '0')
local qty = tonumber(ARGV[1])
if stock < qty then
    return -1
end
redis.call('DECRBY', KEYS[1], qty)
return stock - qty

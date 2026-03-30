local balanceKey = KEYS[1]
local markerKey = KEYS[2]

local points = tonumber(ARGV[1])
local markerTtl = tonumber(ARGV[2])

if redis.call('EXISTS', markerKey) == 1 then
  local currentBalance = tonumber(redis.call('GET', balanceKey) or '0')
  return {2, currentBalance}
end

local balanceAfter = redis.call('INCRBY', balanceKey, points)
redis.call('SET', markerKey, '1', 'EX', markerTtl)

return {1, balanceAfter}

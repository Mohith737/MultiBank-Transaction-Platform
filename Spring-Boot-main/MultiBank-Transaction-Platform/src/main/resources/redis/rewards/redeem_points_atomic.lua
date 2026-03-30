local balanceKey = KEYS[1]
local markerKey = KEYS[2]

local points = tonumber(ARGV[1])
local markerTtl = tonumber(ARGV[2])

if redis.call('EXISTS', markerKey) == 1 then
  local markerStatus = redis.call('HGET', markerKey, 'status')
  if markerStatus == 'APPLIED' then
    local markedBalance = tonumber(redis.call('HGET', markerKey, 'balance_after') or '0')
    return {2, markedBalance}
  end
end

local currentBalance = tonumber(redis.call('GET', balanceKey) or '0')
if currentBalance < points then
  redis.call('HSET', markerKey,
      'status', 'INSUFFICIENT',
      'balance_after', currentBalance,
      'points', points)
  redis.call('EXPIRE', markerKey, markerTtl)
  return {-1, currentBalance}
end

local balanceAfter = redis.call('DECRBY', balanceKey, points)
redis.call('HSET', markerKey,
    'status', 'APPLIED',
    'balance_after', balanceAfter,
    'points', points,
    'rolled_back', '0')
redis.call('EXPIRE', markerKey, markerTtl)

return {1, balanceAfter}

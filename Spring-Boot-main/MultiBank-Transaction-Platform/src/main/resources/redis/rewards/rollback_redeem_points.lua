local balanceKey = KEYS[1]
local markerKey = KEYS[2]

local points = tonumber(ARGV[1])
local markerTtl = tonumber(ARGV[2])

if redis.call('EXISTS', markerKey) == 0 then
  local balanceAfter = redis.call('INCRBY', balanceKey, points)
  return balanceAfter
end

local status = redis.call('HGET', markerKey, 'status')
local rolledBack = redis.call('HGET', markerKey, 'rolled_back')

if status ~= 'APPLIED' then
  local currentBalance = tonumber(redis.call('GET', balanceKey) or '0')
  return currentBalance
end

if rolledBack == '1' then
  local currentBalance = tonumber(redis.call('GET', balanceKey) or '0')
  return currentBalance
end

local balanceAfter = redis.call('INCRBY', balanceKey, points)
redis.call('HSET', markerKey,
    'rolled_back', '1',
    'status', 'ROLLED_BACK',
    'balance_after', balanceAfter)
redis.call('EXPIRE', markerKey, markerTtl)

return balanceAfter

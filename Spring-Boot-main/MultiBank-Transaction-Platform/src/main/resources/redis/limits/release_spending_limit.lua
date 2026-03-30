local reservationKey = KEYS[1]

if redis.call('EXISTS', reservationKey) == 0 then
  return 0
end

local released = redis.call('HGET', reservationKey, 'released')
if released == '1' then
  return 0
end

local amount = tonumber(redis.call('HGET', reservationKey, 'amount') or '0')
local dailyKey = redis.call('HGET', reservationKey, 'dailyKey')
local monthlyKey = redis.call('HGET', reservationKey, 'monthlyKey')

if amount > 0 then
  if dailyKey and redis.call('EXISTS', dailyKey) == 1 then
    local dailyAfter = redis.call('DECRBY', dailyKey, amount)
    if dailyAfter < 0 then
      redis.call('SET', dailyKey, 0)
    end
  end

  if monthlyKey and redis.call('EXISTS', monthlyKey) == 1 then
    local monthlyAfter = redis.call('DECRBY', monthlyKey, amount)
    if monthlyAfter < 0 then
      redis.call('SET', monthlyKey, 0)
    end
  end
end

redis.call('HSET', reservationKey, 'released', '1')
redis.call('EXPIRE', reservationKey, 300)

return 1

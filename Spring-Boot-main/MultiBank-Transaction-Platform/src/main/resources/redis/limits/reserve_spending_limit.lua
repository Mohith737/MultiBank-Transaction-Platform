local dailyKey = KEYS[1]
local monthlyKey = KEYS[2]
local reservationKey = KEYS[3]

local amount = tonumber(ARGV[1])
local perTxLimit = tonumber(ARGV[2])
local dailyLimit = tonumber(ARGV[3])
local monthlyLimit = tonumber(ARGV[4])
local dailyTtl = tonumber(ARGV[5])
local monthlyTtl = tonumber(ARGV[6])
local reservationTtl = tonumber(ARGV[7])

local currentDaily = tonumber(redis.call('GET', dailyKey) or '0')
local currentMonthly = tonumber(redis.call('GET', monthlyKey) or '0')

if redis.call('EXISTS', reservationKey) == 1 then
  return {2, currentDaily, currentMonthly}
end

if amount > perTxLimit then
  return {-1, currentDaily, currentMonthly}
end

if (currentDaily + amount) > dailyLimit then
  return {-2, currentDaily, currentMonthly}
end

if (currentMonthly + amount) > monthlyLimit then
  return {-3, currentDaily, currentMonthly}
end

local newDaily = redis.call('INCRBY', dailyKey, amount)
if newDaily == amount then
  redis.call('EXPIRE', dailyKey, dailyTtl)
end

local newMonthly = redis.call('INCRBY', monthlyKey, amount)
if newMonthly == amount then
  redis.call('EXPIRE', monthlyKey, monthlyTtl)
end

redis.call('HSET', reservationKey,
  'amount', amount,
  'dailyKey', dailyKey,
  'monthlyKey', monthlyKey,
  'released', '0')
redis.call('EXPIRE', reservationKey, reservationTtl)

return {1, newDaily, newMonthly}

-- KEYS: request marker, then ticket counters.
-- ARGV: hold ID, TTL in milliseconds, one quantity per counter, then optional late-payment flag.
-- A late payment lets the DB guard decide if Redis is behind a committed release.
local late = ARGV[#KEYS + 2] == 'late'
if redis.call('EXISTS', KEYS[1]) == 1 then
    return -1
end
for i = 2, #KEYS do
    local remaining = redis.call('GET', KEYS[i])
    if not remaining then
        return -2
    end
    if not late and tonumber(remaining) < tonumber(ARGV[i + 1]) then
        return 0
    end
end
for i = 2, #KEYS do
    local remaining = tonumber(redis.call('GET', KEYS[i]))
    redis.call('SET', KEYS[i], math.max(0, remaining - tonumber(ARGV[i + 1])))
end
redis.call('PSETEX', KEYS[1], ARGV[2], ARGV[1])
return 1

-- KEYS: request marker, then ticket counters.
-- ARGV: hold ID, TTL in milliseconds, then one quantity per counter.
if redis.call('EXISTS', KEYS[1]) == 1 then
    return -1
end
for i = 2, #KEYS do
    local remaining = redis.call('GET', KEYS[i])
    if not remaining then
        return -2
    end
    if tonumber(remaining) < tonumber(ARGV[i + 1]) then
        return 0
    end
end
for i = 2, #KEYS do
    redis.call('DECRBY', KEYS[i], ARGV[i + 1])
end
redis.call('PSETEX', KEYS[1], ARGV[2], ARGV[1])
return 1

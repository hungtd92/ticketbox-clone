-- KEYS: release marker, request marker, then ticket counters.
-- ARGV: hold ID, TTL in milliseconds, mode, then (qty, DB ceiling) pairs.
local mode = ARGV[3]
if mode ~= 'release' and redis.call('GET', KEYS[2]) ~= ARGV[1] then
    return 0
end
if redis.call('EXISTS', KEYS[1]) == 1 then
    return 0
end
for i = 3, #KEYS do
    local remaining = redis.call('GET', KEYS[i])
    local qty = tonumber(ARGV[2 * i - 2])
    local ceiling = tonumber(ARGV[2 * i - 1])
    if mode == 'repair' then
        redis.call('DEL', KEYS[i])
    elseif remaining then
        redis.call('SET', KEYS[i], math.min(tonumber(remaining) + qty, ceiling))
    elseif mode == 'release' then
        redis.call('SET', KEYS[i], ceiling)
    end
end
if mode ~= 'release' then
    redis.call('DEL', KEYS[2])
else
    redis.call('PSETEX', KEYS[1], ARGV[2], ARGV[1])
end
return 1

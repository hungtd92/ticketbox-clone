local config, waiting, tick, open = unpack(KEYS)
local prefix, now, rate, showtime = unpack(ARGV)
now = tonumber(now)
rate = tonumber(rate)
local settings = redis.call('HMGET', config, 'enabled', 'starts', 'ends')
if settings[1] ~= 'true' or now > tonumber(settings[3]) then
    redis.call('SREM', open, showtime)
    return {0, 0}
end
if now < tonumber(settings[2]) then return {0, 0} end
if not redis.call('SET', tick, '1', 'NX', 'PX', 1000) then return {0, 0} end
local admitted = 0
local dropped = 0
while admitted < rate do
    local id = redis.call('ZPOPMIN', waiting)[1]
    if not id then break end
    local entry = prefix .. 'entry:' .. id
    local lastSeen = tonumber(redis.call('HGET', entry, 'lastSeen'))
    if lastSeen and now - lastSeen <= 60000 then
        redis.call('HSET', entry, 'state', 'admitted', 'admittedAt', math.floor(now / 1000) * 1000)
        admitted = admitted + 1
    else
        dropped = dropped + 1
        if lastSeen then redis.call('HSET', entry, 'state', 'expired') end
    end
end
return {admitted, dropped}

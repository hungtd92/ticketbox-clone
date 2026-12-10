local config, waiting, sequence, mapping = unpack(KEYS)
local prefix, user, id, now, showtime = unpack(ARGV)
now = tonumber(now)
local settings = redis.call('HMGET', config, 'enabled', 'starts', 'ends')
if settings[1] ~= 'true' or now < tonumber(settings[2]) - 900000 or now > tonumber(settings[3]) then
    return {}
end
local dropped = 0
local previous = redis.call('GET', mapping)
if previous then
    local entry = prefix .. 'entry:' .. previous
    local state = redis.call('HMGET', entry, 'state', 'lastSeen', 'admittedAt')
    local rank = redis.call('ZRANK', waiting, previous)
    if state[1] == 'waiting' and rank and now - tonumber(state[2]) <= 60000 then
        redis.call('HSET', entry, 'lastSeen', now)
        return {previous, 'waiting', rank + 1}
    end
    if state[1] == 'admitted' and now < tonumber(state[3]) + 600000 then
        return {previous, 'admitted', 0}
    end
    dropped = redis.call('ZREM', waiting, previous)
    if state[1] then redis.call('HSET', entry, 'state', 'expired') end
end
local ttl = math.max(1, tonumber(settings[3]) - now + 86400000)
local entry = prefix .. 'entry:' .. id
redis.call('ZADD', waiting, redis.call('INCR', sequence), id)
redis.call('HSET', entry, 'userId', user, 'joinedAt', now, 'lastSeen', now, 'state', 'waiting')
redis.call('PEXPIRE', entry, ttl)
redis.call('PEXPIRE', sequence, ttl)
redis.call('PEXPIRE', waiting, ttl)
redis.call('SET', mapping, id, 'PX', ttl)
redis.call('SET', 'queue:lookup:' .. id, showtime, 'PX', ttl)
return {id, 'waiting', redis.call('ZRANK', waiting, id) + 1, dropped}

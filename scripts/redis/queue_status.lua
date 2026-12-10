local entry, waiting, config = unpack(KEYS)
local id, user, now, dev = unpack(ARGV)
now = tonumber(now)
local state = redis.call('HMGET', entry, 'userId', 'state', 'lastSeen', 'admittedAt')
if state[1] ~= user then return {} end
local position = 0
local admittedAt = tonumber(state[4]) or 0
local status = state[2]
local admitted, dropped = 0, 0
if status == 'waiting' then
    local rank = redis.call('ZRANK', waiting, id)
    local ends = tonumber(redis.call('HGET', config, 'ends')) or 0
    if not rank or now - tonumber(state[3]) > 60000 or now > ends
        or redis.call('HGET', config, 'enabled') ~= 'true' then
        status = 'expired'
        dropped = redis.call('ZREM', waiting, id)
    elseif dev == 'true' then
        status = 'admitted'
        admitted = 1
        admittedAt = math.floor(now / 1000) * 1000
        redis.call('ZREM', waiting, id)
        redis.call('HSET', entry, 'admittedAt', admittedAt)
    else
        position = rank + 1
    end
elseif status == 'admitted' and now >= admittedAt + 600000 then
    status = 'expired'
end
redis.call('HSET', entry, 'lastSeen', now, 'state', status)
return {status, position, admittedAt, admitted, dropped}

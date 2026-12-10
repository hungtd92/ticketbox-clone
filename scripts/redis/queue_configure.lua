local config, open = KEYS[1], KEYS[2]
local showtime, enabled, starts, ends = unpack(ARGV)
redis.call('HSET', config, 'enabled', enabled, 'starts', starts, 'ends', ends)
if enabled == 'true' then
    redis.call('SADD', open, showtime)
else
    redis.call('SREM', open, showtime)
end
return 1

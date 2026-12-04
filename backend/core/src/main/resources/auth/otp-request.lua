local lock = redis.call('PTTL', KEYS[3])
if lock >= 0 then return -math.max(1, math.ceil(lock / 1000)) end
local cooldown = redis.call('PTTL', KEYS[2])
if cooldown >= 0 then return math.max(1, math.ceil(cooldown / 1000)) end
redis.call('HSET', KEYS[1], 'challenge', ARGV[1], 'failures', 0)
redis.call('EXPIRE', KEYS[1], ARGV[2])
redis.call('SET', KEYS[2], '1', 'EX', ARGV[3])
return 0

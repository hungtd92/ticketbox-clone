local lock = redis.call('PTTL', KEYS[2])
if lock >= 0 then return math.max(1, math.ceil(lock / 1000)) end
local current = redis.call('HGET', KEYS[1], 'challenge')
if not current then return -1 end
if current ~= ARGV[1] then return -2 end
if ARGV[2] == '1' then
    redis.call('DEL', KEYS[1])
    return 0
end
local failures = redis.call('HINCRBY', KEYS[1], 'failures', 1)
if failures < tonumber(ARGV[3]) then return -3 end
redis.call('DEL', KEYS[1])
redis.call('SET', KEYS[2], '1', 'EX', ARGV[4])
return tonumber(ARGV[4])

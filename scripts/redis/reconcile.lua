-- KEYS: ticket counter and last discrepancy. ARGV: observed value (empty for missing), DB
-- availability, run number and observation TTL in milliseconds.
local current = redis.call('GET', KEYS[1])
local observation = redis.call('GET', KEYS[2])
local run = tonumber(ARGV[3])
local previousRun = observation and tonumber(string.match(observation, '^%d+'))

if previousRun and previousRun >= run then
    return 0
end
-- A concurrent inventory operation changed the counter after the job began reading it.
if (current or '') ~= ARGV[1] then
    return 0
end
if not current then
    redis.call('SET', KEYS[1], ARGV[2], 'NX')
    redis.call('DEL', KEYS[2])
    return 0
end
if current == ARGV[2] then
    redis.call('DEL', KEYS[2])
    return 0
end

local value = tonumber(current)
local discrepancy = value and tostring(value - tonumber(ARGV[2])) or 'invalid'
if observation == tostring(run - 1) .. ':' .. discrepancy then
    redis.call('SET', KEYS[1], ARGV[2])
    redis.call('DEL', KEYS[2])
    return 1
end
redis.call('PSETEX', KEYS[2], ARGV[4], ARGV[3] .. ':' .. discrepancy)
return 0

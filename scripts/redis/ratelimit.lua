-- Each key has four arguments: refill tokens per period, period in ms, burst and cost.
-- Credit units are token-milliseconds, keeping fractional refill exact.
local time = redis.call('TIME')
local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local updates = {}
local retry, blocked = 0, 0

for i, key in ipairs(KEYS) do
    local offset = (i - 1) * 4
    local rate, period = tonumber(ARGV[offset + 1]), tonumber(ARGV[offset + 2])
    local burst, cost = tonumber(ARGV[offset + 3]), tonumber(ARGV[offset + 4])
    local capacity, debit = burst * period, cost * period
    local ttl = math.ceil(capacity / rate)
    local saved = redis.call('GET', key)
    local credit = capacity
    local timestamp = now
    if saved then
        local previous, balance = string.match(saved, '^(%d+):(%d+)$')
        timestamp = math.max(now, tonumber(previous))
        credit = math.min(capacity, tonumber(balance) + math.min(ttl, timestamp - tonumber(previous)) * rate)
    end
    if credit < debit then
        local wait = math.ceil(((timestamp - now) + (debit - credit) / rate) / 1000)
        if wait > retry then
            retry, blocked = wait, i
        end
    end
    updates[i] = {string.format('%.0f:%.0f', timestamp, credit - debit), ttl}
end

if blocked ~= 0 then return {0, retry, blocked} end
for i, key in ipairs(KEYS) do
    redis.call('SET', key, updates[i][1], 'PX', updates[i][2])
end
return {1, 0, 0}

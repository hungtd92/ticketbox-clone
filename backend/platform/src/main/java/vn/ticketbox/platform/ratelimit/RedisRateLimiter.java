package vn.ticketbox.platform.ratelimit;

import io.lettuce.core.RedisException;
import io.micrometer.core.instrument.Counter;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import vn.ticketbox.platform.ratelimit.RateLimitProperties.Rule;

final class RedisRateLimiter {
    private static final Logger LOG = LoggerFactory.getLogger(RedisRateLimiter.class);
    private static final RedisScript<List> LIMIT =
            RedisScript.of(new ClassPathResource("redis/ratelimit.lua"), List.class);

    private final StringRedisTemplate redis;
    private final Counter failOpen;
    private final Counter ticketboxFailOpen;

    RedisRateLimiter(StringRedisTemplate redis, Counter failOpen, Counter ticketboxFailOpen) {
        this.redis = redis;
        this.failOpen = failOpen;
        this.ticketboxFailOpen = ticketboxFailOpen;
    }

    Rejection consume(List<Bucket> buckets) {
        var keys = new ArrayList<String>(buckets.size());
        var args = new ArrayList<String>(4 * buckets.size());
        for (Bucket bucket : buckets) {
            Rule rule = bucket.rule();
            keys.add("ratelimit:v2:" + rule.name() + ":" + bucket.identity());
            args.add(Integer.toString(rule.capacity()));
            args.add(Long.toString(rule.period().toMillis()));
            args.add(Integer.toString(rule.capacity()));
            args.add("1");
        }
        try {
            var decision = redis.execute(LIMIT, keys, args.toArray());
            if (decision == null) {
                recordFailure();
                return null;
            }
            if (((Number) decision.get(0)).intValue() == 1) return null;
            int index = ((Number) decision.get(2)).intValue() - 1;
            return new Rejection(buckets.get(index).rule(), ((Number) decision.get(1)).longValue());
        } catch (DataAccessException | RedisException exception) {
            recordFailure();
            return null;
        }
    }

    private void recordFailure() {
        failOpen.increment();
        ticketboxFailOpen.increment();
        LOG.warn("Redis rate limiter unavailable");
    }

    record Bucket(Rule rule, String identity) {}

    record Rejection(Rule rule, long retryAfterSeconds) {}
}

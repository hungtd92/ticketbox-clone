package vn.ticketbox.platform.ratelimit;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisException;
import io.lettuce.core.api.async.RedisAsyncCommands;
import io.micrometer.core.instrument.Counter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;

final class RedisRateLimiter {
    private static final Logger LOG = LoggerFactory.getLogger(RedisRateLimiter.class);
    private final RedisConnectionFactory redis;
    private final Counter failOpen;

    private final Counter ticketboxFailOpen;

    RedisRateLimiter(RedisConnectionFactory redis, Counter failOpen, Counter ticketboxFailOpen) {
        this.redis = redis;
        this.failOpen = failOpen;
        this.ticketboxFailOpen = ticketboxFailOpen;
    }

    @SuppressWarnings("unchecked")
    long retryAfter(RateLimitProperties.Rule rule, String identity) {
        String key = "ratelimit:v1:" + rule.name() + ":" + identity;
        try (var connection = redis.getConnection()) {
            var commands = (RedisAsyncCommands<byte[], byte[]>) connection.getNativeConnection();
            var manager =
                    LettuceBasedProxyManager.builderFor(commands)
                            .withExpirationStrategy(
                                    ExpirationAfterWriteStrategy
                                            .basedOnTimeForRefillingBucketUpToMax(
                                                    Duration.ofSeconds(10)))
                            .build();
            var bucket =
                    manager.builder()
                            .build(key.getBytes(StandardCharsets.UTF_8), rule.configuration());
            var probe = bucket.tryConsumeAndReturnRemaining(1);
            return probe.isConsumed()
                    ? 0
                    : 1 + TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill() - 1);
        } catch (DataAccessException | RedisException exception) {
            failOpen.increment();
            ticketboxFailOpen.increment();
            LOG.warn("Redis rate limiter unavailable");
            return 0;
        }
    }
}

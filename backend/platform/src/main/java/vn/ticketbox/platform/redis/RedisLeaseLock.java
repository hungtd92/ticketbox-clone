package vn.ticketbox.platform.redis;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisLeaseLock {
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final RedisScript<Long> RENEW =
            RedisScript.of(new ClassPathResource("redis/renew-lease.lua"), Long.class);
    private static final RedisScript<Long> RELEASE =
            RedisScript.of(new ClassPathResource("redis/release-lease.lua"), Long.class);

    private final StringRedisTemplate redis;

    public RedisLeaseLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void tryRun(String resource, Consumer<Runnable> action) {
        String key = "ticketbox:io-lease:" + resource;
        String token = UUID.randomUUID().toString();
        if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, LEASE))) {
            runWithLease(key, token, resource, action);
        }
    }

    public void run(String resource, Consumer<Runnable> action) {
        String key = "ticketbox:io-lease:" + resource;
        String token = UUID.randomUUID().toString();
        long start = System.nanoTime();
        while (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, LEASE))) {
            if (System.nanoTime() - start >= WAIT.toNanos()) {
                throw new IllegalStateException("Timed out waiting for lease " + resource);
            }
            try {
                Thread.sleep(Duration.ofMillis(100));
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for lease", failure);
            }
        }

        runWithLease(key, token, resource, action);
    }

    private void runWithLease(
            String key, String token, String resource, Consumer<Runnable> action) {
        try {
            action.accept(
                    () -> {
                        if (!Long.valueOf(1)
                                .equals(
                                        redis.execute(
                                                RENEW,
                                                List.of(key),
                                                token,
                                                Long.toString(LEASE.toMillis())))) {
                            throw new IllegalStateException("Lost lease " + resource);
                        }
                    });
        } finally {
            redis.execute(RELEASE, List.of(key), token);
        }
    }
}

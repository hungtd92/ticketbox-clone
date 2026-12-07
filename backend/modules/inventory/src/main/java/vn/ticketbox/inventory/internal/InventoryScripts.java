package vn.ticketbox.inventory.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
class InventoryScripts {
    private static final DefaultRedisScript<Long> HOLD = script("hold");
    private static final DefaultRedisScript<Long> RELEASE = script("release");

    private static final DefaultRedisScript<Long> RECONCILE = script("reconcile");
    private static final DefaultRedisScript<Long> RESIZE = script("resize");

    private final StringRedisTemplate redis;

    InventoryScripts(StringRedisTemplate redis) {
        this.redis = redis;
    }

    String remaining(UUID showtimeId, UUID ticketTypeId) {
        return redis.opsForValue().get(ticketKey(showtimeId, ticketTypeId));
    }

    void initialize(UUID showtimeId, UUID ticketTypeId, int remaining) {
        redis.opsForValue()
                .setIfAbsent(ticketKey(showtimeId, ticketTypeId), Integer.toString(remaining));
    }

    void resize(UUID showtimeId, UUID ticketTypeId, int delta) {
        redis.execute(
                RESIZE, List.of(ticketKey(showtimeId, ticketTypeId)), Integer.toString(delta));
    }

    long beginReconcile() {
        return redis.opsForValue().increment("inventory:reconcile:run");
    }

    boolean reconcile(
            UUID showtimeId,
            UUID ticketTypeId,
            String cached,
            int expected,
            long run,
            Duration ttl) {
        String key = ticketKey(showtimeId, ticketTypeId);
        return Long.valueOf(1)
                .equals(
                        redis.execute(
                                RECONCILE,
                                List.of(key, key + ":observation"),
                                cached == null ? "" : cached,
                                Integer.toString(expected),
                                Long.toString(run),
                                Long.toString(ttl.toMillis())));
    }

    long hold(
            UUID showtimeId,
            String requestId,
            UUID holdId,
            Duration ttl,
            Map<UUID, Integer> items,
            boolean late) {
        var keys = new ArrayList<String>();
        keys.add(requestKey(showtimeId, requestId));
        var args = new ArrayList<>(List.of(holdId.toString(), Long.toString(ttl.toMillis())));
        items.forEach(
                (id, qty) -> {
                    keys.add(ticketKey(showtimeId, id));
                    args.add(qty.toString());
                });
        if (late) {
            args.add("late");
        }
        return redis.execute(HOLD, keys, args.toArray());
    }

    void release(
            UUID showtimeId,
            String requestId,
            UUID holdId,
            Duration ttl,
            String mode,
            Map<UUID, Integer> items,
            Map<UUID, Integer> ceilings) {
        var keys =
                new ArrayList<>(
                        List.of(
                                prefix(showtimeId) + "released:" + holdId,
                                requestKey(showtimeId, requestId)));
        var args = new ArrayList<>(List.of(holdId.toString(), Long.toString(ttl.toMillis()), mode));
        items.forEach(
                (id, qty) -> {
                    keys.add(ticketKey(showtimeId, id));
                    args.add(qty.toString());
                    args.add(ceilings.getOrDefault(id, Integer.MAX_VALUE).toString());
                });
        redis.execute(RELEASE, keys, args.toArray());
    }

    private static DefaultRedisScript<Long> script(String name) {
        var script = new DefaultRedisScript<Long>();
        script.setLocation(new ClassPathResource("redis/" + name + ".lua"));
        script.setResultType(Long.class);
        return script;
    }

    private static String requestKey(UUID showtimeId, String requestId) {
        return prefix(showtimeId) + "request:" + requestId;
    }

    private static String ticketKey(UUID showtimeId, UUID ticketTypeId) {
        return prefix(showtimeId) + "remaining:" + ticketTypeId;
    }

    private static String prefix(UUID showtimeId) {
        return "inventory:{" + showtimeId + "}:";
    }
}

package vn.ticketbox.queue.internal;

import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.table;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ticketbox.queue.v1.ConfigureShowtimeRequest;
import vn.ticketbox.platform.redis.RedisLeaseLock;

@Component
class QueueConfiguration {
    static final String OPEN = "queue:open";
    private static final RedisScript<Long> CONFIGURE =
            RedisScript.of(new ClassPathResource("redis/queue_configure.lua"), Long.class);

    private static final Table<?> CONFIG = table(name("queue", "showtime_queue_config"));
    private static final Field<UUID> ID = field(name("showtime_id"), UUID.class);
    private static final Field<Boolean> ENABLED = field(name("enabled"), Boolean.class);
    private static final Field<OffsetDateTime> STARTS =
            field(name("sale_starts_at"), OffsetDateTime.class);
    private static final Field<OffsetDateTime> ENDS =
            field(name("sale_ends_at"), OffsetDateTime.class);
    private static final Field<OffsetDateTime> UPDATED =
            field(name("updated_at"), OffsetDateTime.class);

    private final DSLContext db;
    private final StringRedisTemplate redis;
    private final RedisLeaseLock lease;

    QueueConfiguration(DSLContext db, StringRedisTemplate redis, RedisLeaseLock lease) {
        this.db = db;
        this.redis = redis;
        this.lease = lease;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void configure(ConfigureShowtimeRequest request) {
        UUID id = UUID.fromString(request.getShowtimeId());
        boolean enabled = request.getQueueEnabled();
        var starts = timestamp(request.getSaleStartsAtEpochMillis());
        var ends = timestamp(request.getSaleEndsAtEpochMillis());
        db.insertInto(CONFIG)
                .columns(ID, ENABLED, STARTS, ENDS)
                .values(id, enabled, starts, ends)
                .onConflict(ID)
                .doUpdate()
                .set(ENABLED, enabled)
                .set(STARTS, starts)
                .set(ENDS, ends)
                .set(UPDATED, OffsetDateTime.now(ZoneOffset.UTC))
                .where(
                        current(ENABLED)
                                .ne(enabled)
                                .or(current(STARTS).ne(starts))
                                .or(current(ENDS).ne(ends)))
                .execute();
        lease.run("queue-config:" + id, renew -> publish(id, renew));
    }

    void reconcile(Runnable renew) {
        var ids =
                db.select(ID)
                        .from(CONFIG)
                        .where(ENDS.ge(OffsetDateTime.now(ZoneOffset.UTC)))
                        .fetch(ID);
        for (UUID id : ids) {
            renew.run();
            lease.tryRun("queue-config:" + id, check -> publish(id, check));
        }
    }

    private void publish(UUID id, Runnable renew) {
        var config = db.select(ENABLED, STARTS, ENDS).from(CONFIG).where(ID.eq(id)).fetchSingle();
        renew.run();
        redis.execute(
                CONFIGURE,
                List.of("queue:{" + id + "}:config", OPEN),
                id.toString(),
                config.value1().toString(),
                Long.toString(config.value2().toInstant().toEpochMilli()),
                Long.toString(config.value3().toInstant().toEpochMilli()),
                Long.toString(System.currentTimeMillis()));
    }

    private static <T> Field<T> current(Field<T> column) {
        return field(name(CONFIG.getName(), column.getName()), column.getDataType());
    }

    private static OffsetDateTime timestamp(long millis) {
        return Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC);
    }
}

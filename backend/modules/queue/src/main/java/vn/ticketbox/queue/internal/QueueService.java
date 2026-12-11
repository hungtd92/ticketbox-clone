package vn.ticketbox.queue.internal;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import ticketbox.queue.v1.ConfigureShowtimeRequest;
import ticketbox.queue.v1.GetStatusRequest;
import ticketbox.queue.v1.GetStatusResponse;
import ticketbox.queue.v1.JoinRequest;
import ticketbox.queue.v1.JoinResponse;
import ticketbox.queue.v1.QueueState;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.platform.observability.MetricNames;
import vn.ticketbox.platform.observability.TaskTiming;
import vn.ticketbox.platform.security.JwtIssuer;
import vn.ticketbox.queue.api.QueueException;

@Service
public class QueueService {
    private static final RedisScript<List> ADMIT = script("admit", List.class);
    private static final RedisScript<List> JOIN = script("join", List.class);
    private static final RedisScript<List> STATUS = script("status", List.class);

    private final StringRedisTemplate redis;
    private final JwtIssuer issuer;
    private final QueueConfiguration configuration;
    private final int rate;
    private final MeterRegistry metrics;
    private final MultiGauge waiting;
    private final TaskTiming timing;

    QueueService(
            StringRedisTemplate redis,
            JwtIssuer issuer,
            QueueConfiguration configuration,
            MeterRegistry metrics,
            TaskTiming timing,
            @Value("${ticketbox.queue-admit-rate:200}") int rate) {
        if (rate < 1) {
            throw new IllegalArgumentException("Queue admission rate must be positive.");
        }
        this.redis = redis;
        this.issuer = issuer;
        this.configuration = configuration;
        this.rate = rate;
        this.metrics = metrics;
        this.timing = timing;
        this.waiting = MultiGauge.builder(MetricNames.QUEUE_WAITING).register(metrics);
    }

    public JoinResponse join(JoinRequest request) {
        String showtime = UUID.fromString(request.getShowtimeId()).toString();
        String user = UUID.fromString(request.getUserId()).toString();
        String prefix = prefix(showtime);
        var result =
                redis.execute(
                        JOIN,
                        List.of(
                                prefix + "config",
                                prefix + "waiting",
                                prefix + "sequence",
                                prefix + "user:" + user),
                        prefix,
                        user,
                        UuidV7.next().toString(),
                        now(),
                        showtime);
        if (result == null || result.isEmpty()) {
            throw QueueException.notOpen();
        }
        if (result.size() > 3) {
            count(MetricNames.QUEUE_DROPPED, showtime, number(result.get(3)));
        }
        long position = number(result.get(2));
        long ahead = Math.max(0, position - 1);
        return JoinResponse.newBuilder()
                .setQueueId(result.get(0).toString())
                .setState(state(result.get(1)))
                .setPosition(position)
                .setAhead(ahead)
                .setEtaSeconds(ahead / rate)
                .build();
    }

    public GetStatusResponse status(GetStatusRequest request, boolean devAdmit) {
        UUID id = UUID.fromString(request.getQueueId());
        UUID user = UUID.fromString(request.getUserId());
        String showtime = redis.opsForValue().get("queue:lookup:" + id);
        if (showtime == null) {
            throw QueueException.notFound();
        }
        String prefix = prefix(showtime);
        var result =
                redis.execute(
                        STATUS,
                        List.of(prefix + "entry:" + id, prefix + "waiting", prefix + "config"),
                        id.toString(),
                        user.toString(),
                        now(),
                        Boolean.toString(devAdmit));
        if (result == null || result.isEmpty()) {
            throw QueueException.notFound();
        }
        count(MetricNames.QUEUE_ADMITTED, showtime, number(result.get(3)));
        count(MetricNames.QUEUE_DROPPED, showtime, number(result.get(4)));
        QueueState state = state(result.get(0));
        long position = number(result.get(1));
        long ahead = Math.max(0, position - 1);
        var response =
                GetStatusResponse.newBuilder()
                        .setState(state)
                        .setPosition(position)
                        .setAhead(ahead)
                        .setEtaSeconds(ahead / rate);
        if (state == QueueState.QUEUE_STATE_ADMITTED && !devAdmit) {
            Instant admittedAt = Instant.ofEpochMilli(number(result.get(2)));
            response.setQueueToken(
                            issuer.issueQueueToken(user, UUID.fromString(showtime), id, admittedAt))
                    .setTokenExpiresAtEpochSeconds(admittedAt.getEpochSecond() + 600);
        }
        return response.build();
    }

    public void configure(ConfigureShowtimeRequest request) {
        configuration.configure(request);
    }

    void admit(Runnable renew) {
        var showtimes = redis.opsForSet().members(QueueConfiguration.OPEN);
        if (showtimes == null) {
            return;
        }
        for (String showtime : showtimes) {
            renew.run();
            String prefix = prefix(showtime);
            var result =
                    redis.execute(
                            ADMIT,
                            List.of(
                                    prefix + "config",
                                    prefix + "waiting",
                                    prefix + "tick",
                                    QueueConfiguration.OPEN),
                            prefix,
                            now(),
                            Integer.toString(rate),
                            showtime);
            if (result != null) {
                count(MetricNames.QUEUE_ADMITTED, showtime, number(result.get(0)));
                count(MetricNames.QUEUE_DROPPED, showtime, number(result.get(1)));
            }
        }
    }

    @Scheduled(fixedDelay = 15000)
    void refreshWaiting() {
        timing.run("queue_waiting_gauge", this::updateWaitingGauge);
    }

    private void updateWaitingGauge() {
        var showtimes = redis.opsForSet().members(QueueConfiguration.OPEN);
        if (showtimes != null) {
            waiting.register(
                    showtimes.stream()
                            .map(
                                    showtime ->
                                            MultiGauge.Row.of(
                                                    Tags.of("showtime", showtime),
                                                    redis.opsForZSet()
                                                            .zCard(prefix(showtime) + "waiting")))
                            .toList(),
                    true);
        }
    }

    private void count(String name, String showtime, long amount) {
        metrics.counter(name, "showtime", showtime).increment(amount);
    }

    private static <T> RedisScript<T> script(String name, Class<T> type) {
        return RedisScript.of(new ClassPathResource("redis/queue_" + name + ".lua"), type);
    }

    private static String prefix(String showtime) {
        return "queue:{" + showtime + "}:";
    }

    private static String now() {
        return Long.toString(System.currentTimeMillis());
    }

    private static long number(Object value) {
        return ((Number) value).longValue();
    }

    private static QueueState state(Object value) {
        return switch (value.toString()) {
            case "waiting" -> QueueState.QUEUE_STATE_WAITING;
            case "admitted" -> QueueState.QUEUE_STATE_ADMITTED;
            case "expired" -> QueueState.QUEUE_STATE_EXPIRED;
            default -> throw new IllegalStateException("Unknown queue state");
        };
    }
}

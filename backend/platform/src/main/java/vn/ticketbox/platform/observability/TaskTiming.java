package vn.ticketbox.platform.observability;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class TaskTiming {
    private static final Logger LOG = LoggerFactory.getLogger(TaskTiming.class);

    private final MeterRegistry registry;

    private final long logThresholdNanos;

    public TaskTiming(
            ObjectProvider<MeterRegistry> registries,
            @Value("${ticketbox.task-timing.log-threshold:100ms}") Duration logThreshold) {
        this.registry = registries.getIfAvailable(SimpleMeterRegistry::new);
        this.logThresholdNanos = logThreshold.toNanos();
    }

    public void run(String task, Runnable action) {
        var timer = registry.timer("ticketbox.task.duration", "task", task);
        var sample = Timer.start(registry);
        var clock = registry.config().clock();
        var startedAt = Instant.ofEpochMilli(clock.wallTime());
        Throwable failure = null;
        try {
            action.run();
        } catch (RuntimeException | Error error) {
            failure = error;
            throw error;
        } finally {
            long elapsedNanos = sample.stop(timer);
            Level level = Level.DEBUG;
            if (failure != null) {
                level = Level.WARN;
            } else if (elapsedNanos >= logThresholdNanos) {
                level = Level.INFO;
            }
            LOG.atLevel(level)
                    .log(
                            "Task {} startedAt={} finishedAt={} durationMs={} outcome={}",
                            task,
                            startedAt,
                            Instant.ofEpochMilli(clock.wallTime()),
                            elapsedNanos / 1_000_000,
                            failure == null ? "success" : failure.getClass().getSimpleName());
        }
    }
}

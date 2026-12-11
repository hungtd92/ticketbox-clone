package vn.ticketbox.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

class TaskTimingTest {
    @Test
    void logsAccordingToConfiguredThresholdAndRecordsEveryRun() {
        var clock = new MockClock();
        var registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
        var beans = new StaticListableBeanFactory();
        beans.addBean("registry", registry);
        var timing =
                new TaskTiming(beans.getBeanProvider(MeterRegistry.class), Duration.ofMillis(120));
        var failure = new IllegalStateException("test failure");
        var logger = (Logger) LoggerFactory.getLogger(TaskTiming.class);
        var originalLevel = logger.getLevel();
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.setLevel(Level.DEBUG);
        logger.addAppender(events);
        try {
            timing.run("queue_admit", () -> clock.add(Duration.ofMillis(119)));
            timing.run("queue_admit", () -> clock.add(Duration.ofMillis(120)));
            assertThatThrownBy(
                            () ->
                                    timing.run(
                                            "queue_admit",
                                            () -> {
                                                clock.add(Duration.ofMillis(1));
                                                throw failure;
                                            }))
                    .isSameAs(failure);

            assertThat(events.list)
                    .extracting(ILoggingEvent::getLevel)
                    .containsExactly(Level.DEBUG, Level.INFO, Level.WARN);
            assertThat(events.list.get(1).getFormattedMessage())
                    .contains("queue_admit", "startedAt=", "finishedAt=", "durationMs=120");
            assertThat(events.list.get(2).getFormattedMessage())
                    .contains("outcome=IllegalStateException");
            var timer = registry.get("ticketbox.task.duration").tag("task", "queue_admit").timer();
            assertThat(timer.count()).isEqualTo(3);
            assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(240);
        } finally {
            logger.detachAppender(events);
            logger.setLevel(originalLevel);
            events.stop();
        }
    }
}

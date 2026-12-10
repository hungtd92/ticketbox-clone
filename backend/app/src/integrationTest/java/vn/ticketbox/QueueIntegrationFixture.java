package vn.ticketbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.lifecycle.Startables;
import ticketbox.queue.v1.ConfigureShowtimeRequest;
import ticketbox.queue.v1.GetStatusRequest;
import ticketbox.queue.v1.JoinRequest;
import ticketbox.queue.v1.JoinResponse;
import vn.ticketbox.queue.api.QueuePort;

@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"ticketbox.queue-admit-rate=50", "MOCK_PAYMENT_SECRET=test-payment-secret"})
abstract class QueueIntegrationFixture {
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "spring.data.redis.url",
                () -> "redis://%s:%d".formatted(REDIS.getHost(), REDIS.getMappedPort(6379)));
    }

    @Autowired QueuePort queue;
    @Autowired StringRedisTemplate redis;

    final UUID showtime = UUID.randomUUID();

    void configure(Instant starts) {
        queue.configureShowtime(
                ConfigureShowtimeRequest.newBuilder()
                        .setRequestId(UUID.randomUUID().toString())
                        .setShowtimeId(showtime.toString())
                        .setQueueEnabled(true)
                        .setSaleStartsAtEpochMillis(starts.toEpochMilli())
                        .setSaleEndsAtEpochMillis(starts.plusSeconds(3600).toEpochMilli())
                        .build());
    }

    JoinResponse join(UUID user) {
        return queue.join(
                JoinRequest.newBuilder()
                        .setUserId(user.toString())
                        .setShowtimeId(showtime.toString())
                        .setRequestId(UUID.randomUUID().toString())
                        .build());
    }

    GetStatusRequest status(UUID user, JoinResponse entry) {
        return GetStatusRequest.newBuilder()
                .setUserId(user.toString())
                .setQueueId(entry.getQueueId())
                .build();
    }

    String prefix() {
        return "queue:{" + showtime + "}:";
    }
}

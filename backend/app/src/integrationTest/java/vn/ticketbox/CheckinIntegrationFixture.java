package vn.ticketbox;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ticketbox.checkin.v1.RegisterTicketsRequest;
import ticketbox.checkin.v1.RegisteredTicket;
import ticketbox.checkin.v1.Scan;
import ticketbox.checkin.v1.ScanResult;
import ticketbox.checkin.v1.SubmitScansRequest;
import vn.ticketbox.checkin.api.CheckinPort;
import vn.ticketbox.platform.crypto.Ed25519Signer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "MOCK_PAYMENT_SECRET=test-payment-secret")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class CheckinIntegrationFixture {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        AuthTestKeys.configure(registry);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "spring.data.redis.url",
                () -> "redis://%s:%d".formatted(REDIS.getHost(), REDIS.getMappedPort(6379)));
    }

    @Autowired CheckinPort checkin;
    @Autowired Ed25519Signer signer;
    @Autowired JdbcTemplate jdbc;

    final UUID showtime = UUID.randomUUID();
    final UUID ticket = UUID.randomUUID();
    final Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    String qr;

    @BeforeEach
    void register() {
        qr = signer.issue(ticket, showtime, 1, now);
        var request =
                RegisterTicketsRequest.newBuilder()
                        .setRequestId(UUID.randomUUID().toString())
                        .addTickets(
                                RegisteredTicket.newBuilder()
                                        .setTicketId(ticket.toString())
                                        .setShowtimeId(showtime.toString())
                                        .setCode("CODE")
                                        .setTicketTypeName("General")
                                        .setQrVersion(1))
                        .build();
        checkin.registerTickets(request);
        checkin.registerTickets(request);
    }

    String winner() {
        return jdbc.queryForObject(
                "SELECT used_scan_id::text FROM checkin.tickets WHERE ticket_id = ?",
                String.class,
                ticket);
    }

    static Scan scan(String qr, UUID showtime, Instant time) {
        return Scan.newBuilder()
                .setScanId(UUID.randomUUID().toString())
                .setShowtimeId(showtime.toString())
                .setQr(qr)
                .setScannedAt(
                        Timestamp.newBuilder()
                                .setSeconds(time.getEpochSecond())
                                .setNanos(time.getNano()))
                .build();
    }

    ScanResult submit(String device, Scan scan) {
        return checkin.submitScans(
                        SubmitScansRequest.newBuilder()
                                .setRequestId(UUID.randomUUID().toString())
                                .setDeviceId(device)
                                .setGate(device)
                                .addScans(scan)
                                .build())
                .getResults(0);
    }
}

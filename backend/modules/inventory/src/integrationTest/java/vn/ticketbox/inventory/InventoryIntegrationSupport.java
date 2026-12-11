package vn.ticketbox.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.lifecycle.Startables;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.HoldItem;
import ticketbox.inventory.v1.HoldRequest;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.platform.observability.TaskTiming;

@SpringBootTest(
        classes = InventoryIntegrationSupport.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
            "jobrunr.job-scheduler.enabled=false",
            "jobrunr.background-job-server.enabled=false",
            "spring.flyway.schemas=inventory",
            "spring.flyway.locations=classpath:db/migration/inventory"
        })
abstract class InventoryIntegrationSupport {
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7").withExposedPorts(6379);

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @ComponentScan("vn.ticketbox.inventory")
    @Import(TaskTiming.class)
    static class TestApplication {}

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired InventoryPort inventory;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;

    final UUID showtime = UUID.randomUUID();
    final UUID buyer = UUID.randomUUID();

    @AfterEach
    void noOversoldRows() {
        assertThat(
                        jdbc.queryForList(
                                "select id from inventory.ticket_types where sold_qty + held_qty >"
                                        + " total_qty"))
                .isEmpty();
    }

    UUID ticket(int stock, int limit) {
        UUID id = unbookableTicket(stock, limit);
        inventory.setShowtimesBookable(
                ticketbox.inventory.v1.SetShowtimesBookableRequest.newBuilder()
                        .addShowtimeId(showtime.toString())
                        .build());
        return id;
    }

    UUID unbookableTicket(int stock, int limit) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
insert into inventory.ticket_types
    (id, showtime_id, name, price, total_qty, max_per_order, sale_starts_at, sale_ends_at)
values (?, ?, 'Standard', 350000, ?, ?, now() - interval '1 hour', now() + interval '1 hour')
""",
                id,
                showtime,
                stock,
                limit);
        return id;
    }

    HoldRequest.Builder request(UUID user, HoldItem... items) {
        return HoldRequest.newBuilder()
                .setRequestId(UUID.randomUUID().toString())
                .setUserId(user.toString())
                .setShowtimeId(showtime.toString())
                .addAllItems(java.util.List.of(items));
    }

    HoldItem item(UUID ticket, int qty) {
        return HoldItem.newBuilder().setTicketTypeId(ticket.toString()).setQty(qty).build();
    }

    int available(UUID ticket) {
        return inventory
                .getAvailability(
                        GetAvailabilityRequest.newBuilder()
                                .setShowtimeId(showtime.toString())
                                .build())
                .getItemsList()
                .stream()
                .filter(type -> type.getTicketTypeId().equals(ticket.toString()))
                .findFirst()
                .orElseThrow()
                .getRemaining();
    }

    String redisKey(UUID ticket) {
        return "inventory:{" + showtime + "}:remaining:" + ticket;
    }
}

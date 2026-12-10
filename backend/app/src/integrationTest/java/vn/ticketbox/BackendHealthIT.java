package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.endpoint.health.show-components=always")
class BackendHealthIT {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);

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

    @LocalManagementPort private int managementPort;
    @Autowired private TestRestTemplate http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Environment environment;

    @Test
    void actuatorReportsHealthyPostgresAndRedis() {
        var health =
                http.getForEntity(
                        "http://127.0.0.1:" + managementPort + "/actuator/health", JsonNode.class);

        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).isNotNull();
        assertThat(health.getBody().path("status").asText()).isEqualTo("UP");
        var components = health.getBody().path("components");
        assertThat(components.path("db").path("status").asText()).isEqualTo("UP");
        assertThat(components.path("redis").path("status").asText()).isEqualTo("UP");
        assertThat(environment.getProperty("spring.threads.virtual.enabled", Boolean.class))
                .isTrue();
    }

    @Test
    void availabilityIsPublicAndHoldMutationsRequireAuthentication() {
        var id = UUID.randomUUID();
        var availability =
                http.getForEntity("/api/v1/showtimes/{id}/availability", JsonNode.class, id);
        assertThat(availability.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(availability.getHeaders().getCacheControl()).isEqualTo("public, max-age=2");
        assertThat(availability.getBody().path("items").isEmpty()).isTrue();
        assertThat(http.postForEntity("/api/v1/holds", null, JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(
                        http.exchange(
                                        "/api/v1/holds/{id}",
                                        HttpMethod.DELETE,
                                        null,
                                        JsonNode.class,
                                        id)
                                .getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void eachSchemaHasItsOwnSuccessfulFlywayHistory() {
        for (String schema : List.of("app", "queue", "inventory", "checkin")) {
            var migrations =
                    jdbc.queryForList(
                            "SELECT script FROM "
                                    + schema
                                    + ".flyway_schema_history WHERE success AND version = '1'",
                            String.class);
            assertThat(migrations).containsExactly("V1__initialize_schema.sql");
        }
    }

    @Test
    void testProfileDoesNotApplyDevSeeds() {
        for (String schema : List.of("app", "queue", "inventory", "checkin")) {
            var migrations =
                    jdbc.queryForList(
                            "SELECT script FROM " + schema + ".flyway_schema_history",
                            String.class);
            assertThat(migrations).doesNotContain("R__seed_" + schema + ".sql");
        }
    }
}

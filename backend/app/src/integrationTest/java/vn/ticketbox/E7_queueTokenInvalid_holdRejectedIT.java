package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import ticketbox.inventory.v1.CreateTicketTypeRequest;
import ticketbox.inventory.v1.SetShowtimesBookableRequest;
import ticketbox.inventory.v1.TicketTypeSettings;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.platform.security.JwtIssuer;
import vn.ticketbox.queue.internal.QueueAdmitScheduler;

class E7_queueTokenInvalid_holdRejectedIT extends QueueIntegrationFixture {
    @Autowired JwtIssuer tokens;
    @Autowired InventoryPort inventory;
    @Autowired TestRestTemplate http;
    @Autowired QueueAdmitScheduler scheduler;

    @Test
    void E7_rejectsInvalidTokensAndAcceptsAnAdmissionFromTheQueue() {
        UUID buyer = UUID.randomUUID();
        UUID ticket = ticket(showtime, true);
        configure(Instant.now().minusSeconds(60));
        var entry = join(buyer);
        scheduler.admit();
        String valid = queue.getStatus(status(buyer, entry)).getQueueToken();
        assertThat(valid).isNotBlank();
        String badSignature = valid.substring(0, valid.lastIndexOf('.') + 1) + "AAAA";
        Instant now = Instant.now();
        var invalid =
                List.of(
                        badSignature,
                        tokens.issueQueueToken(
                                buyer, showtime, UUID.randomUUID(), now.minusSeconds(601)),
                        tokens.issueQueueToken(UUID.randomUUID(), showtime, UUID.randomUUID(), now),
                        tokens.issueQueueToken(buyer, UUID.randomUUID(), UUID.randomUUID(), now),
                        tokens.issue(buyer, "buyer"));
        assertInvalid(hold(buyer, showtime, ticket, null));
        for (var token : invalid) {
            assertInvalid(hold(buyer, showtime, ticket, token));
        }
        assertThat(hold(buyer, showtime, ticket, valid).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        var headers = new HttpHeaders();
        headers.setBearerAuth(valid);
        assertThat(
                        http.exchange(
                                        "/api/v1/queue/" + entry.getQueueId(),
                                        HttpMethod.GET,
                                        new HttpEntity<>(headers),
                                        JsonNode.class)
                                .getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        headers.setBearerAuth(tokens.issue(UUID.randomUUID(), "buyer"));
        assertThat(
                        http.exchange(
                                        "/api/v1/queue/" + entry.getQueueId(),
                                        HttpMethod.GET,
                                        new HttpEntity<>(headers),
                                        JsonNode.class)
                                .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        headers.setBearerAuth(tokens.issue(buyer, "buyer"));
        headers.set("Idempotency-Key", UUID.randomUUID().toString());
        assertThat(
                        http.exchange(
                                        "/api/v1/dev/queue/" + entry.getQueueId() + "/admit",
                                        HttpMethod.POST,
                                        new HttpEntity<>(headers),
                                        JsonNode.class)
                                .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void permitsHoldsWithoutQueueTokenForRegularShowtimes() {
        assertThat(hold(UUID.randomUUID(), showtime, ticket(showtime, false), null).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
    }

    private UUID ticket(UUID show, boolean required) {
        Instant now = Instant.now();
        var ticket =
                inventory.createTicketType(
                        CreateTicketTypeRequest.newBuilder()
                                .setRequestId(UUID.randomUUID().toString())
                                .setShowtimeId(show.toString())
                                .setSettings(
                                        TicketTypeSettings.newBuilder()
                                                .setName("Standard")
                                                .setPrice(350_000)
                                                .setTotalQty(100)
                                                .setMaxPerOrder(4)
                                                .setSaleStartsAt(
                                                        Timestamp.newBuilder()
                                                                .setSeconds(
                                                                        now.minusSeconds(3600)
                                                                                .getEpochSecond()))
                                                .setSaleEndsAt(
                                                        Timestamp.newBuilder()
                                                                .setSeconds(
                                                                        now.plusSeconds(3600)
                                                                                .getEpochSecond())))
                                .build());
        inventory.setShowtimesBookable(
                SetShowtimesBookableRequest.newBuilder()
                        .addShowtimeId(show.toString())
                        .setQueueRequired(required)
                        .build());
        return UUID.fromString(ticket.getItem().getId());
    }

    private ResponseEntity<JsonNode> hold(UUID buyer, UUID show, UUID ticket, String queueToken) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(tokens.issue(buyer, "buyer"));
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", UUID.randomUUID().toString());
        if (queueToken != null) headers.set("X-Queue-Token", queueToken);
        String body =
                """
                {"showtimeId":"%s","items":[{"ticketTypeId":"%s","qty":1}]}
                """
                        .formatted(show, ticket);
        return http.postForEntity("/api/v1/holds", new HttpEntity<>(body, headers), JsonNode.class);
    }

    private static void assertInvalid(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().path("code").asText()).isEqualTo("queue_token_invalid");
    }
}

package vn.ticketbox.queue.adapter.web;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import ticketbox.queue.v1.GetStatusRequest;
import ticketbox.queue.v1.JoinRequest;
import vn.ticketbox.api.QueueApi;
import vn.ticketbox.api.model.QueueJoinResult;
import vn.ticketbox.api.model.QueueState;
import vn.ticketbox.api.model.QueueStatus;
import vn.ticketbox.queue.api.QueuePort;

@RestController
public class QueueController implements QueueApi {
    private final QueuePort queue;

    QueueController(QueuePort queue) {
        this.queue = queue;
    }

    @Override
    public ResponseEntity<QueueJoinResult> joinQueue(
            String turnstileToken, UUID showtimeId, String idempotencyKey) {
        var result =
                queue.join(
                        JoinRequest.newBuilder()
                                .setShowtimeId(showtimeId.toString())
                                .setUserId(subject())
                                .setRequestId(idempotencyKey)
                                .build());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        new QueueJoinResult(
                                UUID.fromString(result.getQueueId()),
                                state(result.getState()),
                                result.getPosition(),
                                result.getAhead(),
                                result.getEtaSeconds()));
    }

    @Override
    public ResponseEntity<QueueStatus> getQueueStatus(UUID queueId) {
        var result = queue.getStatus(statusRequest(queueId));
        var body =
                new QueueStatus(
                        state(result.getState()),
                        result.getPosition(),
                        result.getAhead(),
                        result.getEtaSeconds());
        if (result.hasQueueToken()) {
            body.queueToken(result.getQueueToken())
                    .tokenExpiresAt(
                            Instant.ofEpochSecond(result.getTokenExpiresAtEpochSeconds())
                                    .atOffset(ZoneOffset.UTC));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    static GetStatusRequest statusRequest(UUID queueId) {
        return GetStatusRequest.newBuilder()
                .setQueueId(queueId.toString())
                .setUserId(subject())
                .build();
    }

    private static String subject() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private static QueueState state(ticketbox.queue.v1.QueueState state) {
        return switch (state) {
            case QUEUE_STATE_WAITING -> QueueState.WAITING;
            case QUEUE_STATE_ADMITTED -> QueueState.ADMITTED;
            case QUEUE_STATE_EXPIRED -> QueueState.EXPIRED;
            default -> throw new IllegalStateException("Unknown queue state");
        };
    }
}

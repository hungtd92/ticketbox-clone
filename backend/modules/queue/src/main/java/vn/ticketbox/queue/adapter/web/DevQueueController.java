package vn.ticketbox.queue.adapter.web;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.DevQueueApi;
import vn.ticketbox.queue.internal.QueueService;

@Profile("dev")
@RestController
public class DevQueueController implements DevQueueApi {
    private final QueueService queue;

    DevQueueController(QueueService queue) {
        this.queue = queue;
    }

    @Override
    public ResponseEntity<Void> admitDevQueue(UUID queueId, String idempotencyKey) {
        queue.status(QueueController.statusRequest(queueId), true);
        return ResponseEntity.noContent().build();
    }
}

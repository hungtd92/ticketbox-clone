package vn.ticketbox.queue.adapter.inprocess;

import org.springframework.stereotype.Component;
import ticketbox.queue.v1.ConfigureShowtimeRequest;
import ticketbox.queue.v1.ConfigureShowtimeResponse;
import ticketbox.queue.v1.GetStatusRequest;
import ticketbox.queue.v1.GetStatusResponse;
import ticketbox.queue.v1.JoinRequest;
import ticketbox.queue.v1.JoinResponse;
import vn.ticketbox.queue.api.QueuePort;
import vn.ticketbox.queue.internal.QueueService;

@Component
public class InProcessQueueAdapter implements QueuePort {
    private final QueueService queue;

    InProcessQueueAdapter(QueueService queue) {
        this.queue = queue;
    }

    @Override
    public JoinResponse join(JoinRequest request) {
        return queue.join(request);
    }

    @Override
    public GetStatusResponse getStatus(GetStatusRequest request) {
        return queue.status(request, false);
    }

    @Override
    public ConfigureShowtimeResponse configureShowtime(ConfigureShowtimeRequest request) {
        queue.configure(request);
        return ConfigureShowtimeResponse.getDefaultInstance();
    }
}

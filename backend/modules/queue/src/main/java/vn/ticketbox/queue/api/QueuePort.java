package vn.ticketbox.queue.api;

import ticketbox.queue.v1.ConfigureShowtimeRequest;
import ticketbox.queue.v1.ConfigureShowtimeResponse;
import ticketbox.queue.v1.GetStatusRequest;
import ticketbox.queue.v1.GetStatusResponse;
import ticketbox.queue.v1.JoinRequest;
import ticketbox.queue.v1.JoinResponse;

public interface QueuePort {
    JoinResponse join(JoinRequest request);

    GetStatusResponse getStatus(GetStatusRequest request);

    ConfigureShowtimeResponse configureShowtime(ConfigureShowtimeRequest request);
}

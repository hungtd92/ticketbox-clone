package vn.ticketbox.inventory.adapter.inprocess;

import org.springframework.stereotype.Component;
import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.ConfirmResponse;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.GetAvailabilityResponse;
import ticketbox.inventory.v1.HoldRequest;
import ticketbox.inventory.v1.HoldResponse;
import ticketbox.inventory.v1.ReleaseRequest;
import ticketbox.inventory.v1.ReleaseResponse;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.inventory.internal.HoldService;

@Component
class InProcessInventoryAdapter implements InventoryPort {
    private final HoldService holds;

    InProcessInventoryAdapter(HoldService holds) {
        this.holds = holds;
    }

    @Override
    public HoldResponse hold(HoldRequest request) {
        return holds.hold(request);
    }

    @Override
    public ReleaseResponse release(ReleaseRequest request) {
        holds.release(request.getRequestId(), request.getHoldId(), request.getUserId());
        return ReleaseResponse.getDefaultInstance();
    }

    @Override
    public ConfirmResponse confirm(ConfirmRequest request) {
        holds.confirm(request.getRequestId(), request.getHoldId());
        return ConfirmResponse.getDefaultInstance();
    }

    @Override
    public GetAvailabilityResponse getAvailability(GetAvailabilityRequest request) {
        return holds.getAvailability(request.getShowtimeId());
    }
}

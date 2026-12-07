package vn.ticketbox.inventory.adapter.inprocess;

import org.springframework.stereotype.Component;
import ticketbox.inventory.v1.*;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.inventory.internal.HoldService;
import vn.ticketbox.inventory.internal.TicketTypeService;

@Component
class InProcessInventoryAdapter implements InventoryPort {
    private final HoldService holds;

    private final TicketTypeService ticketTypes;

    InProcessInventoryAdapter(HoldService holds, TicketTypeService ticketTypes) {
        this.holds = holds;
        this.ticketTypes = ticketTypes;
    }

    @Override
    public HoldResponse hold(HoldRequest request) {
        return holds.hold(request);
    }

    @Override
    public GetHoldResponse getHold(GetHoldRequest request) {
        return holds.getHold(request);
    }

    @Override
    public ReleaseResponse release(ReleaseRequest request) {
        holds.release(request.getRequestId(), request.getHoldId(), request.getUserId());
        return ReleaseResponse.getDefaultInstance();
    }

    @Override
    public ConfirmResponse confirm(ConfirmRequest request) {
        return ConfirmResponse.newBuilder()
                .setResult(holds.confirm(request.getRequestId(), request.getHoldId()))
                .build();
    }

    @Override
    public GetAvailabilityResponse getAvailability(GetAvailabilityRequest request) {
        return holds.getAvailability(request.getShowtimeId());
    }

    @Override
    public ListTicketTypesResponse listTicketTypes(ListTicketTypesRequest request) {
        return ticketTypes.list(request);
    }

    @Override
    public CreateTicketTypeResponse createTicketType(CreateTicketTypeRequest request) {
        return ticketTypes.create(request);
    }

    @Override
    public UpdateTicketTypeResponse updateTicketType(UpdateTicketTypeRequest request) {
        return ticketTypes.update(request);
    }

    @Override
    public DeleteTicketTypeResponse deleteTicketType(DeleteTicketTypeRequest request) {
        return ticketTypes.delete(request);
    }

    @Override
    public GetAvailabilitySummaryResponse getAvailabilitySummary(
            GetAvailabilitySummaryRequest request) {
        return ticketTypes.summary(request);
    }

    @Override
    public SetShowtimesBookableResponse setShowtimesBookable(SetShowtimesBookableRequest request) {
        return ticketTypes.setBookable(request);
    }
}

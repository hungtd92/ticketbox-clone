package vn.ticketbox.inventory.api;

import ticketbox.inventory.v1.*;

public interface InventoryPort {
    HoldResponse hold(HoldRequest request);

    GetHoldResponse getHold(GetHoldRequest request);

    ReleaseResponse release(ReleaseRequest request);

    ConfirmResponse confirm(ConfirmRequest request);

    GetAvailabilityResponse getAvailability(GetAvailabilityRequest request);

    ListTicketTypesResponse listTicketTypes(ListTicketTypesRequest request);

    CreateTicketTypeResponse createTicketType(CreateTicketTypeRequest request);

    UpdateTicketTypeResponse updateTicketType(UpdateTicketTypeRequest request);

    DeleteTicketTypeResponse deleteTicketType(DeleteTicketTypeRequest request);

    GetAvailabilitySummaryResponse getAvailabilitySummary(GetAvailabilitySummaryRequest request);

    SetShowtimesBookableResponse setShowtimesBookable(SetShowtimesBookableRequest request);
}

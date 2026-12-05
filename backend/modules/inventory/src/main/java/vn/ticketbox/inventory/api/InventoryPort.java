package vn.ticketbox.inventory.api;

import ticketbox.inventory.v1.ConfirmRequest;
import ticketbox.inventory.v1.ConfirmResponse;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.GetAvailabilityResponse;
import ticketbox.inventory.v1.HoldRequest;
import ticketbox.inventory.v1.HoldResponse;
import ticketbox.inventory.v1.ReleaseRequest;
import ticketbox.inventory.v1.ReleaseResponse;

public interface InventoryPort {
    HoldResponse hold(HoldRequest request);

    ReleaseResponse release(ReleaseRequest request);

    ConfirmResponse confirm(ConfirmRequest request);

    GetAvailabilityResponse getAvailability(GetAvailabilityRequest request);
}

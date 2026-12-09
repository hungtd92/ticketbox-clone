package vn.ticketbox.checkin.api;

import ticketbox.checkin.v1.GetManifestRequest;
import ticketbox.checkin.v1.GetManifestResponse;
import ticketbox.checkin.v1.RegisterTicketsRequest;
import ticketbox.checkin.v1.RegisterTicketsResponse;
import ticketbox.checkin.v1.SubmitScansRequest;
import ticketbox.checkin.v1.SubmitScansResponse;

public interface CheckinPort {
    RegisterTicketsResponse registerTickets(RegisterTicketsRequest request);

    GetManifestResponse getManifest(GetManifestRequest request);

    SubmitScansResponse submitScans(SubmitScansRequest request);
}

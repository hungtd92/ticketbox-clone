package vn.ticketbox.checkin.adapter.inprocess;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import ticketbox.checkin.v1.GetManifestRequest;
import ticketbox.checkin.v1.GetManifestResponse;
import ticketbox.checkin.v1.RegisterTicketsRequest;
import ticketbox.checkin.v1.RegisterTicketsResponse;
import ticketbox.checkin.v1.SubmitScansRequest;
import ticketbox.checkin.v1.SubmitScansResponse;
import vn.ticketbox.checkin.api.CheckinPort;
import vn.ticketbox.checkin.internal.CheckinService;

@Component
@ConditionalOnProperty(
        prefix = "ticketbox.checkin",
        name = "mode",
        havingValue = "inprocess",
        matchIfMissing = true)
class InProcessCheckinAdapter implements CheckinPort {
    private final CheckinService service;

    InProcessCheckinAdapter(CheckinService service) {
        this.service = service;
    }

    @Override
    public RegisterTicketsResponse registerTickets(RegisterTicketsRequest request) {
        return service.registerTickets(request);
    }

    @Override
    public GetManifestResponse getManifest(GetManifestRequest request) {
        return service.getManifest(request);
    }

    @Override
    public SubmitScansResponse submitScans(SubmitScansRequest request) {
        return service.submitScans(request);
    }
}

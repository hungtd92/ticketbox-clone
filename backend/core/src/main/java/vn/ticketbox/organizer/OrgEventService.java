package vn.ticketbox.organizer;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.ticketbox.api.model.OrgEvent;
import vn.ticketbox.api.model.OrgEventInput;
import vn.ticketbox.api.model.OrgEventPatch;
import vn.ticketbox.api.model.OrgShowtime;
import vn.ticketbox.api.model.OrgShowtimeInput;
import vn.ticketbox.api.model.OrgShowtimePatch;
import vn.ticketbox.catalog.EventService;
import vn.ticketbox.organizer.internal.OrgAccessGuard;

@Service
class OrgEventService {
    private final EventService events;
    private final OrgAccessGuard access;

    OrgEventService(EventService events, OrgAccessGuard access) {
        this.events = events;
        this.access = access;
    }

    List<OrgEvent> list(UUID user) {
        return events.list(access.readable(user));
    }

    OrgEvent get(UUID user, UUID id) {
        return events.get(access.readable(user), id);
    }

    OrgEvent create(UUID user, OrgEventInput input) {
        var writable = access.writable(user);
        if (writable.isEmpty()) {
            throw new OrganizerException(
                    HttpStatus.FORBIDDEN,
                    "organizer_not_approved",
                    "An approved organizer membership with editing permissions is required.");
        }
        return events.create(writable.getFirst(), input);
    }

    OrgEvent update(UUID user, UUID id, OrgEventPatch input) {
        return events.update(access.writable(user), id, input);
    }

    void delete(UUID user, UUID id) {
        events.delete(access.writable(user), id);
    }

    OrgEvent submit(UUID user, UUID id) {
        return events.submit(access.writable(user), id);
    }

    List<OrgShowtime> showtimes(UUID user, UUID event) {
        return events.showtimes(access.readable(user), event);
    }

    OrgShowtime createShowtime(UUID user, UUID event, OrgShowtimeInput input) {
        return events.createShowtime(access.writable(user), event, input);
    }

    OrgShowtime updateShowtime(UUID user, UUID id, OrgShowtimePatch input) {
        return events.updateShowtime(access.writable(user), id, input);
    }

    void deleteShowtime(UUID user, UUID id) {
        events.deleteShowtime(access.writable(user), id);
    }

    OrgEvent cover(UUID user, UUID event, byte[] contents) {
        return events.cover(access.writable(user), event, contents);
    }
}

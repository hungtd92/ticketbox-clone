package vn.ticketbox.organizer;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.ticketbox.api.OrganizerApi;
import vn.ticketbox.api.model.OrgEvent;
import vn.ticketbox.api.model.OrgEventInput;
import vn.ticketbox.api.model.OrgEventPatch;
import vn.ticketbox.api.model.OrgShowtime;
import vn.ticketbox.api.model.OrgShowtimeInput;
import vn.ticketbox.api.model.OrgShowtimePatch;
import vn.ticketbox.api.model.OrgShowtimeStats;
import vn.ticketbox.api.model.Organizer;
import vn.ticketbox.api.model.OrganizerInput;

@RestController
class OrgEventController implements OrganizerApi {
    private final OrganizerService organizers;
    private final OrgEventService events;
    private final OrgTicketTypeService ticketTypes;

    private final OrgStatsService stats;

    OrgEventController(
            OrganizerService organizers,
            OrgEventService events,
            OrgTicketTypeService ticketTypes,
            OrgStatsService stats) {
        this.organizers = organizers;
        this.events = events;
        this.ticketTypes = ticketTypes;
        this.stats = stats;
    }

    @Override
    public ResponseEntity<OrgShowtimeStats> getOrgShowtimeStats(UUID id, String cursor) {
        return ResponseEntity.ok(stats.read(user(), id, cursor));
    }

    @Override
    public ResponseEntity<Organizer> registerOrganizer(String key, OrganizerInput input) {
        validateKey(key);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizers.register(user(), input.getName()));
    }

    @Override
    public ResponseEntity<Organizer> getOrganizer() {
        return ResponseEntity.ok(organizers.profile(user()));
    }

    @Override
    public ResponseEntity<List<OrgEvent>> listOrgEvents() {
        return ResponseEntity.ok(events.list(user()));
    }

    @Override
    public ResponseEntity<OrgEvent> createOrgEvent(String key, OrgEventInput input) {
        validateKey(key);
        return ResponseEntity.status(HttpStatus.CREATED).body(events.create(user(), input));
    }

    @Override
    public ResponseEntity<OrgEvent> getOrgEvent(UUID id) {
        return ResponseEntity.ok(events.get(user(), id));
    }

    @Override
    public ResponseEntity<OrgEvent> updateOrgEvent(UUID id, OrgEventPatch input) {
        return ResponseEntity.ok(events.update(user(), id, input));
    }

    @Override
    public ResponseEntity<Void> deleteOrgEvent(UUID id) {
        events.delete(user(), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<OrgEvent> submitOrgEvent(UUID id, String key) {
        validateKey(key);
        return ResponseEntity.ok(events.submit(user(), id));
    }

    @Override
    public ResponseEntity<List<OrgShowtime>> listOrgShowtimes(UUID id) {
        return ResponseEntity.ok(events.showtimes(user(), id));
    }

    @Override
    public ResponseEntity<OrgShowtime> createOrgShowtime(
            UUID id, String key, OrgShowtimeInput input) {
        validateKey(key);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(events.createShowtime(user(), id, input));
    }

    @Override
    public ResponseEntity<OrgShowtime> updateOrgShowtime(UUID id, OrgShowtimePatch input) {
        return ResponseEntity.ok(events.updateShowtime(user(), id, input));
    }

    @Override
    public ResponseEntity<Void> deleteOrgShowtime(UUID id) {
        events.deleteShowtime(user(), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<OrgEvent> uploadOrgCover(UUID id, String key, MultipartFile file) {
        validateKey(key);
        try {
            return ResponseEntity.ok(events.cover(user(), id, file.getBytes()));
        } catch (IOException ex) {
            throw new OrganizerException(
                    HttpStatus.BAD_REQUEST,
                    "upload_invalid",
                    "The uploaded file could not be read.");
        }
    }

    @Override
    public ResponseEntity<List<vn.ticketbox.api.model.OrgTicketType>> listOrgTicketTypes(UUID id) {
        return ResponseEntity.ok(ticketTypes.list(user(), id));
    }

    @Override
    public ResponseEntity<vn.ticketbox.api.model.OrgTicketType> createOrgTicketType(
            UUID id, String key, vn.ticketbox.api.model.CreateTicketTypeRequest input) {
        validateKey(key);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ticketTypes.create(user(), id, key, input));
    }

    @Override
    public ResponseEntity<vn.ticketbox.api.model.OrgTicketType> updateOrgTicketType(
            UUID id, vn.ticketbox.api.model.TicketTypeSettings input) {
        return ResponseEntity.ok(ticketTypes.update(user(), id, input));
    }

    @Override
    public ResponseEntity<Void> deleteOrgTicketType(UUID id) {
        ticketTypes.delete(user(), id);
        return ResponseEntity.noContent().build();
    }

    private static UUID user() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    private static void validateKey(String key) {
        if (key.isBlank() || key.length() > 128) {
            throw new OrganizerException(
                    HttpStatus.BAD_REQUEST, "http_400", "Invalid Idempotency-Key.");
        }
    }
}

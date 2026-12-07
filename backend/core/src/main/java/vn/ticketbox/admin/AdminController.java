package vn.ticketbox.admin;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.admin.internal.AuditLog;
import vn.ticketbox.api.AdminApi;
import vn.ticketbox.api.model.AdminAuditPage;
import vn.ticketbox.api.model.AdminEvent;
import vn.ticketbox.api.model.AdminEventDetail;
import vn.ticketbox.api.model.AdminOrganizer;
import vn.ticketbox.api.model.ReviewRejection;
import vn.ticketbox.catalog.EventService;
import vn.ticketbox.organizer.OrganizerService;
import vn.ticketbox.platform.error.BusinessException;

@RestController
class AdminController implements AdminApi {
    private final OrganizerService organizers;
    private final EventService events;
    private final AuditLog audit;
    private final vn.ticketbox.inventory.api.InventoryPort inventoryPort;

    AdminController(
            OrganizerService organizers,
            EventService events,
            AuditLog audit,
            vn.ticketbox.inventory.api.InventoryPort inventoryPort) {
        this.organizers = organizers;
        this.events = events;
        this.audit = audit;
        this.inventoryPort = inventoryPort;
    }

    @Override
    public ResponseEntity<List<AdminOrganizer>> listAdminOrganizers(String status) {
        validateStatus("pending", status);
        return ResponseEntity.ok(organizers.pending());
    }

    @Override
    public ResponseEntity<List<AdminEvent>> listAdminEvents(String status) {
        validateStatus("review", status);
        var items = events.awaitingReview();
        var names =
                organizers.names(
                        items.stream()
                                .map(EventService.ReviewItem::organizerId)
                                .distinct()
                                .toList());
        return ResponseEntity.ok(
                items.stream()
                        .map(
                                item ->
                                        new AdminEvent(
                                                item.id(),
                                                item.title(),
                                                names.get(item.organizerId()),
                                                item.submittedAt()))
                        .toList());
    }

    @Override
    public ResponseEntity<AdminEventDetail> getAdminEvent(UUID id) {
        var detail = events.reviewDetail(id);
        var organizer = organizers.reviewProfile(detail.organizerId());
        var types =
                inventoryPort.listTicketTypes(
                        ticketbox.inventory.v1.ListTicketTypesRequest.newBuilder()
                                .addAllShowtimeId(
                                        detail.showtimes().stream()
                                                .map(showtime -> showtime.getId().toString())
                                                .toList())
                                .build());
        return ResponseEntity.ok(
                new AdminEventDetail(
                                detail.event(),
                                organizer.getName(),
                                organizer.getStatus().getValue(),
                                detail.showtimes())
                        .ticketTypeCount(types.getItemsCount())
                        .ticketTotalQty(
                                types.getItemsList().stream()
                                        .mapToLong(type -> type.getSettings().getTotalQty())
                                        .sum()));
    }

    @Override
    public ResponseEntity<Void> approveAdminOrganizer(UUID id, String key) {
        validateKey(key);
        organizers.review(id, actor(), null);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> rejectAdminOrganizer(
            UUID id, String key, @RequestBody(required = false) ReviewRejection rejection) {
        validateKey(key);
        organizers.review(id, actor(), note(rejection));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> approveAdminEvent(UUID id, String key) {
        validateKey(key);
        events.review(id, actor(), null);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> rejectAdminEvent(
            UUID id, String key, @RequestBody(required = false) ReviewRejection rejection) {
        validateKey(key);
        events.review(id, actor(), note(rejection));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<AdminAuditPage> listAdminAuditLogs(UUID cursor, Integer limit) {
        return ResponseEntity.ok(audit.page(cursor, limit));
    }

    private static UUID actor() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    private static String note(ReviewRejection rejection) {
        String value = rejection == null ? null : rejection.getNote();
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 1000) {
            throw new AdminException(
                    "review_note_required",
                    "A rejection note of 1 to 1000 characters is required.");
        }
        return trimmed;
    }

    private static void validateKey(String key) {
        if (key.isBlank() || key.length() > 128) {
            throw new AdminException("http_400", "Invalid Idempotency-Key.");
        }
    }

    private static void validateStatus(String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AdminException("http_400", "Invalid review status.");
        }
    }

    private static final class AdminException extends BusinessException {
        AdminException(String code, String detail) {
            super(HttpStatus.BAD_REQUEST, code, detail);
        }
    }
}

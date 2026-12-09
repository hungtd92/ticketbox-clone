package vn.ticketbox.organizer;

import com.google.protobuf.Timestamp;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import ticketbox.checkin.v1.GetManifestRequest;
import ticketbox.checkin.v1.Scan;
import ticketbox.checkin.v1.SubmitScansRequest;
import vn.ticketbox.api.OrgCheckinApi;
import vn.ticketbox.api.model.CheckinManifest;
import vn.ticketbox.api.model.CheckinManifestTicket;
import vn.ticketbox.api.model.CheckinQrKey;
import vn.ticketbox.api.model.CheckinScan;
import vn.ticketbox.api.model.CheckinScanBatch;
import vn.ticketbox.api.model.CheckinScanResult;
import vn.ticketbox.api.model.CheckinScanResults;
import vn.ticketbox.api.model.CheckinShowtime;
import vn.ticketbox.checkin.api.CheckinPort;
import vn.ticketbox.organizer.internal.OrgAccessGuard;

@RestController
class OrgCheckinController implements OrgCheckinApi {
    private static final CacheControl MANIFEST_CACHE = CacheControl.noCache().cachePrivate();
    private final CheckinPort checkin;
    private final OrgAccessGuard access;

    OrgCheckinController(CheckinPort checkin, OrgAccessGuard access) {
        this.checkin = checkin;
        this.access = access;
    }

    @Override
    public ResponseEntity<List<CheckinShowtime>> listCheckinShowtimes() {
        return ResponseEntity.ok(
                access.checkinShowtimes(currentUser()).stream()
                        .map(
                                showtime ->
                                        new CheckinShowtime(
                                                showtime.id(),
                                                showtime.title(),
                                                showtime.startsAt(),
                                                showtime.venueName()))
                        .toList());
    }

    @Override
    public ResponseEntity<CheckinManifest> getCheckinManifest(UUID id, String ifNoneMatch) {
        requireAccess(Set.of(id));
        var source =
                checkin.getManifest(
                        GetManifestRequest.newBuilder().setShowtimeId(id.toString()).build());
        var etag = etag(source.toBuilder().clearGeneratedAt().build().toByteArray());
        var key = source.getQrKey();
        var tickets =
                source.getTicketsList().stream()
                        .map(
                                ticket ->
                                        new CheckinManifestTicket(
                                                        UUID.fromString(ticket.getTicketId()),
                                                        ticket.getCode(),
                                                        ticket.getTicketTypeName(),
                                                        CheckinManifestTicket.StatusEnum.fromValue(
                                                                enumValue(
                                                                        ticket.getStatus().name(),
                                                                        "TICKET_STATUS_")),
                                                        ticket.getQrVersion())
                                                .usedAt(
                                                        ticket.hasUsedAt()
                                                                ? offset(ticket.getUsedAt())
                                                                : null)
                                                .usedGate(
                                                        ticket.hasUsedGate()
                                                                ? ticket.getUsedGate()
                                                                : null))
                        .toList();
        return ResponseEntity.ok()
                .cacheControl(MANIFEST_CACHE)
                .eTag(etag)
                .body(
                        new CheckinManifest(
                                id,
                                offset(source.getGeneratedAt()),
                                new CheckinQrKey(
                                        key.getKid(),
                                        CheckinQrKey.AlgEnum.fromValue(key.getAlg()),
                                        key.getPublicKey()),
                                tickets));
    }

    @Override
    public ResponseEntity<CheckinScanResults> submitCheckinScans(
            String key, CheckinScanBatch batch) {
        if (batch.getScans().stream().anyMatch(java.util.Objects::isNull)) {
            throw new OrganizerException(HttpStatus.BAD_REQUEST, "http_400", "Invalid scan batch.");
        }
        requireAccess(
                batch.getScans().stream()
                        .map(CheckinScan::getShowtimeId)
                        .collect(Collectors.toSet()));
        var request =
                SubmitScansRequest.newBuilder()
                        .setRequestId(key)
                        .setDeviceId(batch.getDeviceId())
                        .setGate(batch.getGate());
        for (var scan : batch.getScans()) {
            var instant = scan.getScannedAt().toInstant();
            request.addScans(
                    Scan.newBuilder()
                            .setScanId(scan.getScanId().toString())
                            .setShowtimeId(scan.getShowtimeId().toString())
                            .setQr(scan.getQr())
                            .setScannedAt(
                                    Timestamp.newBuilder()
                                            .setSeconds(instant.getEpochSecond())
                                            .setNanos(instant.getNano())));
        }
        var results =
                checkin.submitScans(request.build()).getResultsList().stream()
                        .map(
                                result ->
                                        new CheckinScanResult(
                                                        UUID.fromString(result.getScanId()),
                                                        CheckinScanResult.OutcomeEnum.fromValue(
                                                                enumValue(
                                                                        result.getOutcome().name(),
                                                                        "SCAN_OUTCOME_")))
                                                .ticketId(
                                                        result.hasTicketId()
                                                                ? UUID.fromString(
                                                                        result.getTicketId())
                                                                : null)
                                                .firstScannedAt(
                                                        result.hasFirstScannedAt()
                                                                ? offset(result.getFirstScannedAt())
                                                                : null)
                                                .firstGate(
                                                        result.hasFirstGate()
                                                                ? result.getFirstGate()
                                                                : null))
                        .toList();
        return ResponseEntity.ok(new CheckinScanResults(results));
    }

    private void requireAccess(Set<UUID> showtimes) {
        if (!access.canCheckIn(currentUser(), showtimes)) {
            throw new OrganizerException(
                    HttpStatus.NOT_FOUND, "showtime_not_found", "Showtime not found.");
        }
    }

    private static UUID currentUser() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }

    private static String enumValue(String name, String prefix) {
        return name.substring(prefix.length()).toLowerCase(Locale.ROOT);
    }

    private static String etag(byte[] contents) {
        try {
            return "W/\""
                    + HexFormat.of()
                            .formatHex(MessageDigest.getInstance("SHA-256").digest(contents))
                    + "\"";
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static OffsetDateTime offset(Timestamp value) {
        return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()).atOffset(ZoneOffset.UTC);
    }
}

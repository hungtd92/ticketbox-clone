package vn.ticketbox.checkin.internal;

import com.google.protobuf.Timestamp;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ticketbox.checkin.v1.GetManifestRequest;
import ticketbox.checkin.v1.GetManifestResponse;
import ticketbox.checkin.v1.ManifestTicket;
import ticketbox.checkin.v1.QrKey;
import ticketbox.checkin.v1.RegisterTicketsRequest;
import ticketbox.checkin.v1.RegisterTicketsResponse;
import ticketbox.checkin.v1.Scan;
import ticketbox.checkin.v1.ScanOutcome;
import ticketbox.checkin.v1.ScanResult;
import ticketbox.checkin.v1.SubmitScansRequest;
import ticketbox.checkin.v1.SubmitScansResponse;
import ticketbox.checkin.v1.TicketStatus;
import vn.ticketbox.checkin.api.CheckinException;
import vn.ticketbox.platform.crypto.Ed25519Signer;
import vn.ticketbox.platform.observability.MetricNames;

@Service
public class CheckinService {
    private final MeterRegistry metrics;
    private final DSLContext db;
    private final Ed25519Signer signer;
    private final TransactionTemplate transaction;

    CheckinService(
            DSLContext db,
            Ed25519Signer signer,
            PlatformTransactionManager manager,
            MeterRegistry metrics) {
        this.db = db;
        this.signer = signer;
        this.metrics = metrics;
        this.transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public RegisterTicketsResponse registerTickets(RegisterTicketsRequest request) {
        transaction.executeWithoutResult(
                status -> {
                    var inserts =
                            request.getTicketsList().stream()
                                    .sorted(Comparator.comparing(ticket -> ticket.getTicketId()))
                                    .map(
                                            ticket ->
                                                    db.query(
                                                            """
INSERT INTO checkin.tickets (ticket_id, showtime_id, code, ticket_type_name, qr_version)
VALUES (?, ?, ?, ?, ?) ON CONFLICT (ticket_id) DO NOTHING
""",
                                                            UUID.fromString(ticket.getTicketId()),
                                                            UUID.fromString(ticket.getShowtimeId()),
                                                            ticket.getCode(),
                                                            ticket.getTicketTypeName(),
                                                            ticket.getQrVersion()))
                                    .toList();
                    if (!inserts.isEmpty()) {
                        db.batch(inserts).execute();
                    }
                });
        return RegisterTicketsResponse.getDefaultInstance();
    }

    public GetManifestResponse getManifest(GetManifestRequest request) {
        var manifest =
                GetManifestResponse.newBuilder()
                        .setShowtimeId(request.getShowtimeId())
                        .setGeneratedAt(timestamp(Instant.now()))
                        .setQrKey(
                                QrKey.newBuilder()
                                        .setAlg("EdDSA")
                                        .setKid(signer.keyId())
                                        .setPublicKey(signer.rawPublicKey()));
        for (var row :
                db.fetch(
                        """
SELECT ticket_id, code, ticket_type_name, status, qr_version, used_at, used_gate
FROM checkin.tickets WHERE showtime_id = ? ORDER BY ticket_id
""",
                        UUID.fromString(request.getShowtimeId()))) {
            var ticket =
                    ManifestTicket.newBuilder()
                            .setTicketId(row.get("ticket_id", UUID.class).toString())
                            .setCode(row.get("code", String.class))
                            .setTicketTypeName(row.get("ticket_type_name", String.class))
                            .setQrVersion(row.get("qr_version", Integer.class))
                            .setStatus(
                                    "revoked".equals(row.get("status", String.class))
                                            ? TicketStatus.TICKET_STATUS_REVOKED
                                            : TicketStatus.TICKET_STATUS_VALID);
            var usedAt = row.get("used_at", OffsetDateTime.class);
            if (usedAt != null) {
                ticket.setUsedAt(timestamp(usedAt.toInstant()))
                        .setUsedGate(row.get("used_gate", String.class));
            }
            manifest.addTickets(ticket);
        }
        return manifest.build();
    }

    public SubmitScansResponse submitScans(SubmitScansRequest request) {
        if (request.getScansCount() == 0
                || request.getScansCount() > 500
                || request.getRequestId().isBlank()
                || request.getRequestId().length() > 128
                || request.getDeviceId().isBlank()
                || request.getGate().isBlank()) {
            throw new CheckinException(
                    HttpStatus.BAD_REQUEST, "invalid_scan_batch", "Invalid scan batch.");
        }
        var response = SubmitScansResponse.newBuilder();
        var received = Instant.now().truncatedTo(ChronoUnit.MICROS);
        for (var scan : request.getScansList()) {
            var qr = signer.readTicket(scan.getQr()).orElse(null);
            ScanResult result = transaction.execute(status -> submit(request, scan, qr, received));
            metrics.counter(
                            MetricNames.SCANS,
                            "outcome",
                            result.getOutcome()
                                    .name()
                                    .substring("SCAN_OUTCOME_".length())
                                    .toLowerCase(java.util.Locale.ROOT))
                    .increment();
            response.addResults(result);
        }
        return response.build();
    }

    private ScanResult submit(
            SubmitScansRequest batch, Scan scan, Ed25519Signer.TicketClaims qr, Instant received) {
        var scanId = UUID.fromString(scan.getScanId());
        var showtime = UUID.fromString(scan.getShowtimeId());
        var scanned =
                effectiveTime(
                                Instant.ofEpochSecond(
                                        scan.getScannedAt().getSeconds(),
                                        scan.getScannedAt().getNanos()),
                                received)
                        .atOffset(ZoneOffset.UTC);
        // Claim the scan before taking any ticket lock. The placeholder is invisible until commit.
        int claimed =
                db.execute(
                        """
INSERT INTO checkin.scans (scan_id, showtime_id, device_id, gate, scanned_at, received_at, outcome)
VALUES (?, ?, ?, ?, CAST(? AS timestamptz), CAST(? AS timestamptz), 'invalid_signature')
ON CONFLICT (scan_id) DO NOTHING
""",
                        scanId,
                        showtime,
                        batch.getDeviceId(),
                        batch.getGate(),
                        scanned,
                        received.atOffset(ZoneOffset.UTC));
        if (claimed == 0) {
            return replay(scanId, showtime);
        }
        var result = ScanResult.newBuilder().setScanId(scanId.toString());
        if (qr == null) {
            return result.setOutcome(ScanOutcome.SCAN_OUTCOME_INVALID_SIGNATURE).build();
        }
        if (!showtime.equals(qr.showtimeId())) {
            result.setOutcome(ScanOutcome.SCAN_OUTCOME_WRONG_SHOWTIME);
        } else {
            decide(batch, scanId, showtime, scanned, qr, result);
        }
        var saved = result.build();
        db.execute(
                """
UPDATE checkin.scans
SET ticket_id = CAST(? AS uuid), outcome = ?, first_scanned_at = CAST(? AS timestamptz), first_gate = ?
WHERE scan_id = ?
""",
                saved.hasTicketId() ? qr.ticketId() : null,
                saved.getOutcome()
                        .name()
                        .substring("SCAN_OUTCOME_".length())
                        .toLowerCase(Locale.ROOT),
                saved.hasFirstScannedAt() ? offset(saved.getFirstScannedAt()) : null,
                saved.hasFirstGate() ? saved.getFirstGate() : null,
                scanId);
        return saved;
    }

    private void decide(
            SubmitScansRequest batch,
            UUID scanId,
            UUID showtime,
            OffsetDateTime scanned,
            Ed25519Signer.TicketClaims qr,
            ScanResult.Builder result) {
        var ticket =
                db.fetchOne(
                        """
                        SELECT qr_version, status, used_scan_id, used_at, used_gate
                        FROM checkin.tickets WHERE ticket_id = ? AND showtime_id = ? FOR UPDATE
                        """,
                        qr.ticketId(),
                        showtime);
        if (ticket == null) {
            result.setOutcome(ScanOutcome.SCAN_OUTCOME_UNKNOWN_TICKET);
            return;
        }
        result.setTicketId(qr.ticketId().toString());
        if ("revoked".equals(ticket.get("status", String.class))
                || qr.version() != ticket.get("qr_version", Integer.class)) {
            result.setOutcome(ScanOutcome.SCAN_OUTCOME_REVOKED);
            return;
        }
        int changed =
                db.execute(
                        WINNER_UPDATE,
                        scanned,
                        scanId,
                        batch.getGate(),
                        batch.getDeviceId(),
                        qr.ticketId(),
                        scanned,
                        scanned,
                        scanId);
        if (changed == 1) {
            var previous = ticket.get("used_scan_id", UUID.class);
            if (previous != null) {
                db.execute(
                        "UPDATE checkin.scans SET superseded = true WHERE scan_id = ?", previous);
            }
            result.setOutcome(ScanOutcome.SCAN_OUTCOME_ACCEPTED);
        } else {
            withFirstScan(
                    result.setOutcome(ScanOutcome.SCAN_OUTCOME_ALREADY_USED),
                    ticket,
                    "used_at",
                    "used_gate");
        }
    }

    static final String WINNER_UPDATE =
            """
UPDATE checkin.tickets
SET used_at = CAST(? AS timestamptz), used_scan_id = ?, used_gate = ?, used_device_id = ?, updated_at = now()
WHERE ticket_id = ? AND (used_at IS NULL OR used_at > CAST(? AS timestamptz)
    OR (used_at = CAST(? AS timestamptz) AND used_scan_id > ?))
""";

    private ScanResult replay(UUID scanId, UUID showtime) {
        var row =
                db.fetchOne(
                        """
                        SELECT ticket_id, outcome, first_scanned_at, first_gate
                        FROM checkin.scans WHERE scan_id = ? AND showtime_id = ?
                        """,
                        scanId,
                        showtime);
        if (row == null) {
            throw new CheckinException(HttpStatus.NOT_FOUND, "scan_not_found", "Scan not found.");
        }
        var result =
                ScanResult.newBuilder()
                        .setScanId(scanId.toString())
                        .setOutcome(
                                ScanOutcome.valueOf(
                                        "SCAN_OUTCOME_"
                                                + row.get("outcome", String.class)
                                                        .toUpperCase(Locale.ROOT)));
        var ticket = row.get("ticket_id", UUID.class);
        if (ticket != null) {
            result.setTicketId(ticket.toString());
        }
        return withFirstScan(result, row, "first_scanned_at", "first_gate").build();
    }

    private static ScanResult.Builder withFirstScan(
            ScanResult.Builder result, Record row, String timeField, String gateField) {
        var first = row.get(timeField, OffsetDateTime.class);
        if (first != null) {
            result.setFirstScannedAt(timestamp(first.toInstant()))
                    .setFirstGate(row.get(gateField, String.class));
        }
        return result;
    }

    static Instant effectiveTime(Instant scanned, Instant received) {
        return (scanned.isAfter(received.plusSeconds(120)) ? received : scanned)
                .truncatedTo(ChronoUnit.MICROS);
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    private static OffsetDateTime offset(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos())
                .atOffset(ZoneOffset.UTC);
    }
}

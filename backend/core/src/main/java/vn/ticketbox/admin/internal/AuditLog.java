package vn.ticketbox.admin.internal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import vn.ticketbox.api.model.AdminAuditEntry;
import vn.ticketbox.api.model.AdminAuditPage;
import vn.ticketbox.catalog.EventReviewed;
import vn.ticketbox.catalog.SearchReindexRequested;
import vn.ticketbox.organizer.OrganizerReviewed;
import vn.ticketbox.platform.id.UuidV7;

@Component
public class AuditLog {
    private final JdbcTemplate jdbc;

    AuditLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @ApplicationModuleListener
    public void onEventReviewed(EventReviewed event) {
        append(
                event.sourceEventId(),
                event.actorUserId(),
                event.action(),
                "event",
                event.targetId(),
                event.note(),
                event.occurredAt());
    }

    @ApplicationModuleListener
    public void onOrganizerReviewed(OrganizerReviewed event) {
        append(
                event.sourceEventId(),
                event.actorUserId(),
                event.action(),
                "organizer",
                event.targetId(),
                event.note(),
                event.occurredAt());
    }

    @ApplicationModuleListener
    public void onSearchReindexRequested(SearchReindexRequested event) {
        append(
                event.sourceEventId(),
                event.actorUserId(),
                "reindex",
                "search",
                event.sourceEventId(),
                null,
                event.occurredAt());
    }

    private void append(
            UUID source,
            UUID actor,
            String action,
            String type,
            UUID target,
            String note,
            Instant time) {
        jdbc.update(
                """
INSERT INTO app.audit_logs
    (id, source_event_id, actor_user_id, action, target_type, target_id, note, created_at)
VALUES (?, ?, ?, ?, ?, ?, ?, ?)
ON CONFLICT (source_event_id) DO NOTHING
""",
                UuidV7.next(),
                source,
                actor,
                action,
                type,
                target,
                note,
                time.atOffset(ZoneOffset.UTC));
    }

    public AdminAuditPage page(UUID cursor, int limit) {
        var entries =
                jdbc.query(
                        """
                        SELECT * FROM app.audit_logs
                        WHERE CAST(? AS uuid) IS NULL OR (created_at, id) <
                            (SELECT created_at, id FROM app.audit_logs WHERE id = ?)
                        ORDER BY created_at DESC, id DESC LIMIT ?
                        """,
                        (row, index) ->
                                new AdminAuditEntry(
                                                row.getObject("id", UUID.class),
                                                row.getObject("actor_user_id", UUID.class),
                                                AdminAuditEntry.ActionEnum.fromValue(
                                                        row.getString("action")),
                                                AdminAuditEntry.TargetTypeEnum.fromValue(
                                                        row.getString("target_type")),
                                                row.getObject("target_id", UUID.class),
                                                row.getObject("created_at", OffsetDateTime.class))
                                        .note(row.getString("note")),
                        cursor,
                        cursor,
                        limit + 1);
        return entries.size() > limit
                ? new AdminAuditPage(entries.subList(0, limit))
                        .nextCursor(entries.get(limit - 1).getId())
                : new AdminAuditPage(entries);
    }
}

package vn.ticketbox.ticketing.internal;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import vn.ticketbox.ordering.OrderEvents.ConfirmedItem;
import vn.ticketbox.ordering.OrderEvents.OrderConfirmed;
import vn.ticketbox.platform.crypto.Ed25519Signer;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.ticketing.TicketsIssued;

@Component
class OrderConfirmedListener {
    private final JdbcClient db;
    private final Ed25519Signer signer;
    private final ApplicationEventPublisher events;

    OrderConfirmedListener(JdbcClient db, Ed25519Signer signer, ApplicationEventPublisher events) {
        this.db = db;
        this.signer = signer;
        this.events = events;
    }

    @ApplicationModuleListener
    public void onOrderConfirmed(OrderConfirmed event) {
        var issued = new ArrayList<UUID>();
        Instant now = Instant.now();
        for (var line : event.items()) {
            for (int seq = 1; seq <= line.qty(); seq++) {
                issue(event, line, seq, now).ifPresent(issued::add);
            }
        }
        if (!issued.isEmpty()) {
            events.publishEvent(new TicketsIssued(event.orderId(), event.userId(), issued));
        }
    }

    private java.util.Optional<UUID> issue(
            OrderConfirmed order, ConfirmedItem line, int seq, Instant now) {
        UUID id = UuidV7.next();
        String qr = signer.issue(id, order.showtimeId(), 1, now);
        for (int attempt = 0; attempt < 5; attempt++) {
            if (db.sql(
                                    """
INSERT INTO app.tickets
  (id, order_id, order_item_id, seq, owner_user_id, showtime_id,
   ticket_type_id, ticket_type_name, code, qr_payload, issued_at)
VALUES (:id, :order, :item, :seq, :owner, :showtime, :type, :name, :code, :qr, :issued)
ON CONFLICT DO NOTHING
""")
                            .param("id", id)
                            .param("order", order.orderId())
                            .param("item", line.orderItemId())
                            .param("seq", seq)
                            .param("owner", order.userId())
                            .param("showtime", order.showtimeId())
                            .param("type", line.ticketTypeId())
                            .param("name", line.name())
                            .param("code", TicketCode.next())
                            .param("qr", qr)
                            .param("issued", now.atOffset(ZoneOffset.UTC))
                            .update()
                    == 1) {
                return java.util.Optional.of(id);
            }
            if (db.sql(
                            "SELECT EXISTS (SELECT 1 FROM app.tickets WHERE order_item_id = :item"
                                    + " AND seq = :seq)")
                    .param("item", line.orderItemId())
                    .param("seq", seq)
                    .query(Boolean.class)
                    .single()) {
                return java.util.Optional.empty();
            }
        }
        throw new IllegalStateException("Could not allocate a unique ticket code");
    }
}

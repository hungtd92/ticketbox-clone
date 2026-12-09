package vn.ticketbox.ticketing.internal;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import ticketbox.checkin.v1.RegisterTicketsRequest;
import ticketbox.checkin.v1.RegisteredTicket;
import vn.ticketbox.checkin.api.CheckinPort;
import vn.ticketbox.ticketing.TicketsIssued;

@Component
class CheckinRegistrationListener {
    private final JdbcClient db;
    private final CheckinPort checkin;

    CheckinRegistrationListener(JdbcClient db, CheckinPort checkin) {
        this.db = db;
        this.checkin = checkin;
    }

    @ApplicationModuleListener
    public void register(TicketsIssued event) {
        var tickets =
                db.sql(
                                """
                                SELECT id, showtime_id, code, ticket_type_name, version
                                FROM app.tickets WHERE order_id = :order AND id IN (:ids)
                                """)
                        .param("order", event.orderId())
                        .param("ids", event.ticketIds())
                        .query(
                                (row, index) ->
                                        RegisteredTicket.newBuilder()
                                                .setTicketId(row.getString("id"))
                                                .setShowtimeId(row.getString("showtime_id"))
                                                .setCode(row.getString("code"))
                                                .setTicketTypeName(
                                                        row.getString("ticket_type_name"))
                                                .setQrVersion(row.getInt("version"))
                                                .build())
                        .list();
        checkin.registerTickets(
                RegisterTicketsRequest.newBuilder()
                        .setRequestId(event.orderId().toString())
                        .addAllTickets(tickets)
                        .build());
    }
}

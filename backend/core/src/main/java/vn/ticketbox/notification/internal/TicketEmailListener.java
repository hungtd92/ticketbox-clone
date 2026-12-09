package vn.ticketbox.notification.internal;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.mail.MessagingException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.util.HtmlUtils;
import vn.ticketbox.api.model.MyTicket;
import vn.ticketbox.auth.AuthService;
import vn.ticketbox.platform.redis.RedisLeaseLock;
import vn.ticketbox.ticketing.TicketService;
import vn.ticketbox.ticketing.TicketsIssued;

@Component
class TicketEmailListener {
    private static final DateTimeFormatter SHOWTIME =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy", Locale.ROOT)
                    .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final JdbcClient db;
    private final JavaMailSender mail;
    private final TicketService tickets;
    private final AuthService auth;
    private final RedisLeaseLock deliveryLock;
    private final String from;
    private final String link;

    TicketEmailListener(
            JdbcClient db,
            JavaMailSender mail,
            TicketService tickets,
            AuthService auth,
            RedisLeaseLock deliveryLock,
            @Value("${ticketbox.auth.mail-from}") String from,
            @Value("${ticketbox.qr.tickets-url}") String link) {
        this.db = db;
        this.mail = mail;
        this.tickets = tickets;
        this.auth = auth;
        this.from = from;
        this.link = link;
        this.deliveryLock = deliveryLock;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void send(TicketsIssued event) {
        deliveryLock.run(
                "ticket-email:" + event.orderId(),
                renew -> {
                    if (alreadySent(event)) {
                        return;
                    }
                    var issued = tickets.issuedTickets(event);
                    String recipient = auth.emailFor(event.userId()).orElseThrow();
                    deliver(event, recipient, issued, renew);
                    db.sql(
                                    """
                                    INSERT INTO app.sent_notifications (order_id, type)
                                    VALUES (:order, 'tickets') ON CONFLICT DO NOTHING
                                    """)
                            .param("order", event.orderId())
                            .update();
                });
    }

    private boolean alreadySent(TicketsIssued event) {
        return db.sql(
                        "SELECT EXISTS (SELECT 1 FROM app.sent_notifications WHERE order_id ="
                                + " :order AND type = 'tickets')")
                .param("order", event.orderId())
                .query(Boolean.class)
                .single();
    }

    private void deliver(
            TicketsIssued event, String recipient, List<MyTicket> issued, Runnable renew) {
        try {
            var message = mail.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(recipient);
            helper.setSubject("Vé của bạn từ VéHub");
            message.setHeader("Message-ID", "<tickets-" + event.orderId() + "@vehub.local>");

            var showtime = issued.getFirst();
            var html =
                    new StringBuilder("<h1>")
                            .append(HtmlUtils.htmlEscape(showtime.getEventName()))
                            .append("</h1><p>")
                            .append(SHOWTIME.format(showtime.getStartsAt()))
                            .append("</p>");
            for (MyTicket ticket : issued) {
                html.append("<p>")
                        .append(HtmlUtils.htmlEscape(ticket.getCode()))
                        .append(" · ")
                        .append(HtmlUtils.htmlEscape(ticket.getTicketTypeName()))
                        .append("</p>")
                        .append("<img alt=\"Mã QR\" width=\"256\" height=\"256\" src=\"cid:qr-")
                        .append(ticket.getId())
                        .append("\">");
            }
            html.append("<p><a href=\"")
                    .append(HtmlUtils.htmlEscape(link))
                    .append("\">Vé của tôi</a></p>");
            helper.setText(html.toString(), true);
            for (MyTicket ticket : issued) {
                helper.addInline(
                        "qr-" + ticket.getId(),
                        new ByteArrayResource(png(ticket.getQrPayload())),
                        "image/png");
            }
            renew.run();
            mail.send(message);
        } catch (MessagingException
                | WriterException
                | IOException
                | org.springframework.mail.MailException exception) {
            // Exception details from the mail transport can include recipient addresses.
            throw new IllegalStateException("Ticket email delivery failed");
        }
    }

    private static byte[] png(String payload) throws WriterException, IOException {
        var matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 256, 256);
        var image =
                new BufferedImage(
                        matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                image.getRaster().setSample(x, y, 0, matrix.get(x, y) ? 0 : 1);
            }
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }
}

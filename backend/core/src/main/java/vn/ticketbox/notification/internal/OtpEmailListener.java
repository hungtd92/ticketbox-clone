package vn.ticketbox.notification.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import vn.ticketbox.auth.OtpRequested;

@Component
class OtpEmailListener {
    private static final Logger LOG = LoggerFactory.getLogger(OtpEmailListener.class);

    private final JavaMailSender mail;
    private final String from;

    OtpEmailListener(JavaMailSender mail, @Value("${ticketbox.auth.mail-from}") String from) {
        this.mail = mail;
        this.from = from;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void send(OtpRequested event) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(event.email());
        message.setSubject("Mã đăng nhập VéHub");
        message.setText(
                "Mã đăng nhập của bạn là " + event.code() + ". Mã có hiệu lực trong 5 phút.");
        try {
            mail.send(message);
        } catch (MailException e) {
            LOG.warn("OTP email delivery failed");
        }
    }
}

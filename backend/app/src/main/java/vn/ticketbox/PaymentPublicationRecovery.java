package vn.ticketbox;

import java.time.Instant;
import org.jobrunr.jobs.annotations.Recurring;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.stereotype.Component;
import vn.ticketbox.ordering.OrderEvents.OrderConfirmed;
import vn.ticketbox.ordering.OrderEvents.OrderPaid;
import vn.ticketbox.ordering.PaymentEvents.PaymentFailed;
import vn.ticketbox.ordering.PaymentEvents.PaymentSucceeded;
import vn.ticketbox.ticketing.TicketsIssued;

@Component
public class PaymentPublicationRecovery {
    private final IncompleteEventPublications publications;

    PaymentPublicationRecovery(IncompleteEventPublications publications) {
        this.publications = publications;
    }

    @Recurring(id = "payment-publications", interval = "PT15S")
    public void retry() {
        var cutoff = Instant.now().minusSeconds(30);
        publications.resubmitIncompletePublications(
                publication ->
                        publication.getPublicationDate().isBefore(cutoff)
                                && (publication.getEvent() instanceof PaymentSucceeded
                                        || publication.getEvent() instanceof PaymentFailed
                                        || publication.getEvent() instanceof OrderPaid
                                        || publication.getEvent() instanceof OrderConfirmed
                                        || publication.getEvent() instanceof TicketsIssued));
    }
}

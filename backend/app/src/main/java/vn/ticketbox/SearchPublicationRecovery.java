package vn.ticketbox;

import java.time.Duration;
import java.time.Instant;
import org.jobrunr.jobs.annotations.Recurring;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.stereotype.Component;
import vn.ticketbox.catalog.CatalogPriceChanged;
import vn.ticketbox.catalog.EventReviewed;
import vn.ticketbox.catalog.SearchIndexer;
import vn.ticketbox.catalog.SearchReindexRequested;

@Component
public class SearchPublicationRecovery {
    private static final Logger LOG = LoggerFactory.getLogger(SearchPublicationRecovery.class);
    private final SearchIndexer search;
    private final IncompleteEventPublications publications;
    private final boolean dev;
    private volatile boolean initialized;

    SearchPublicationRecovery(
            SearchIndexer search,
            IncompleteEventPublications publications,
            Environment environment) {
        this.search = search;
        this.publications = publications;
        this.dev = environment.acceptsProfiles(Profiles.of("dev"));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        if (search.configured() && !initialized) {
            try {
                search.initialize(dev);
                initialized = true;
            } catch (RuntimeException ex) {
                LOG.warn(
                        "Search initialization failed; JobRunr will retry ({})",
                        ex.getClass().getSimpleName());
            }
        }
    }

    @Recurring(id = "catalog-search-publications", interval = "PT15S")
    public void retry() {
        if (!search.healthy()) {
            return;
        }
        initialize();
        var cutoff = Instant.now().minus(Duration.ofSeconds(5));
        publications.resubmitIncompletePublications(
                publication ->
                        publication.getPublicationDate().isBefore(cutoff)
                                && (publication.getEvent() instanceof SearchReindexRequested
                                        || publication.getEvent() instanceof CatalogPriceChanged
                                        || (publication.getEvent() instanceof EventReviewed review
                                                && "approve".equals(review.action()))));
    }
}

package vn.ticketbox;

import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.CatalogApi;
import vn.ticketbox.api.model.PublicEventCard;
import vn.ticketbox.api.model.PublicEventDetail;
import vn.ticketbox.api.model.PublicEventPage;
import vn.ticketbox.catalog.PublicCatalogService;
import vn.ticketbox.organizer.OrganizerService;

@RestController
class PublicEventController implements CatalogApi {
    private final PublicCatalogService catalog;
    private final OrganizerService organizers;

    PublicEventController(PublicCatalogService catalog, OrganizerService organizers) {
        this.catalog = catalog;
        this.organizers = organizers;
    }

    @Override
    public ResponseEntity<PublicEventPage> listPublicEvents(
            String category, String city, String price, String when, String cursor, Integer limit) {
        return cached(catalog.list(category, city, price, when, cursor, limit));
    }

    @Override
    public ResponseEntity<PublicEventCard> getFeaturedEvent() {
        return cached(catalog.featured());
    }

    @Override
    public ResponseEntity<PublicEventDetail> getPublicEvent(String slug) {
        var detail = catalog.detail(slug);
        return cached(detail.event().organizerName(organizers.name(detail.organizerId())));
    }

    @Override
    public ResponseEntity<PublicEventDetail> getPublicEventForShowtime(UUID id) {
        return getPublicEvent(catalog.slugForShowtime(id));
    }

    private static <T> ResponseEntity<T> cached(T body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=30")
                .body(body);
    }
}

@Configuration(proxyBeanMethods = false)
class CatalogClockConfiguration {
    @Bean
    Clock catalogClock() {
        return Clock.systemUTC();
    }
}

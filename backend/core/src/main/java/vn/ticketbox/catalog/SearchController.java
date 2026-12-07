package vn.ticketbox.catalog;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.SearchAdminApi;
import vn.ticketbox.api.SearchApi;
import vn.ticketbox.api.model.SearchEventPage;

@RestController
class SearchController implements SearchApi, SearchAdminApi {
    private final SearchIndexer search;

    SearchController(SearchIndexer search) {
        this.search = search;
    }

    @Override
    public ResponseEntity<SearchEventPage> searchEvents(
            String q,
            String category,
            String city,
            String price,
            String when,
            Integer page,
            Integer limit) {
        return ResponseEntity.ok(search.search(q, category, city, price, when, page, limit));
    }

    @Override
    public ResponseEntity<Void> reindexSearch(String key) {
        if (key.isBlank() || key.length() > 128) {
            throw new CatalogException(
                    HttpStatus.BAD_REQUEST, "http_400", "Invalid Idempotency-Key.");
        }
        search.requestReindex(
                UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName()));
        return ResponseEntity.accepted().build();
    }
}

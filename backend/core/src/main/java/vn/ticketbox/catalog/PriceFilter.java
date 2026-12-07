package vn.ticketbox.catalog;

import org.springframework.http.HttpStatus;

enum PriceFilter {
    FREE("= 0"),
    UNDER_500K("> 0 AND %s < 500000"),
    PRICE_500K_1M(">= 500000 AND %s <= 1000000"),
    OVER_1M("> 1000000");

    private final String condition;

    PriceFilter(String condition) {
        this.condition = condition;
    }

    static PriceFilter from(String value) {
        return switch (value == null ? "" : value) {
            case "" -> null;
            case "free" -> FREE;
            case "under_500k" -> UNDER_500K;
            case "500k_1m" -> PRICE_500K_1M;
            case "over_1m" -> OVER_1M;
            default ->
                    throw new CatalogException(
                            HttpStatus.BAD_REQUEST, "http_400", "Invalid price filter.");
        };
    }

    String expression(String field) {
        return field + " " + condition.formatted(field);
    }
}

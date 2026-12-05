CREATE INDEX events_published_category_slug_idx
    ON app.events (category, slug) WHERE status = 'published';

CREATE INDEX venues_city_idx ON app.venues (city, id);
CREATE INDEX showtimes_venue_starts_idx ON app.showtimes (venue_id, starts_at);

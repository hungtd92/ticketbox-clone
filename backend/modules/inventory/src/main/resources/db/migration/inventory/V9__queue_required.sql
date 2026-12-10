ALTER TABLE inventory.bookable_showtimes
    ADD COLUMN queue_required boolean NOT NULL DEFAULT false;

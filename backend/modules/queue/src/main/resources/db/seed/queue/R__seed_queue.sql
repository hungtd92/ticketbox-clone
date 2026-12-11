INSERT INTO queue.showtime_queue_config (showtime_id, enabled, sale_starts_at, sale_ends_at)
VALUES ('019b76da-a800-7000-8000-000000000046', true,
        now() - interval '1 day', now() + interval '40 days 23 hours')
ON CONFLICT DO NOTHING;

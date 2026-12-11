INSERT INTO queue.showtime_queue_config (showtime_id, enabled, sale_starts_at, sale_ends_at)
VALUES ('019b76da-a800-7000-8100-00000000000a', true,
        now() - interval '1 day', now() + interval '29 days')
ON CONFLICT DO NOTHING;

INSERT INTO inventory.bookable_showtimes (showtime_id, queue_required)
VALUES ('019b76da-a800-7000-8100-00000000000a', true),
       ('019b76da-a800-7000-8100-00000000000b', false)
ON CONFLICT DO NOTHING;

INSERT INTO inventory.ticket_types (id, showtime_id, name, price, total_qty, max_per_order, sale_starts_at, sale_ends_at)
SELECT id::uuid, showtime::uuid, name, price, total_qty, 4,
       now() - interval '1 day', now() + interval '29 days'
FROM (VALUES
    ('019b76da-a800-7000-8100-000000000011', '019b76da-a800-7000-8100-00000000000a', 'Standard', 100000, 2800 / ${loadCapacityDivisor}),
    ('019b76da-a800-7000-8100-000000000012', '019b76da-a800-7000-8100-00000000000a', 'Premium', 200000, 1600 / ${loadCapacityDivisor}),
    ('019b76da-a800-7000-8100-000000000013', '019b76da-a800-7000-8100-00000000000a', 'VIP', 300000, 600 / ${loadCapacityDivisor}),
    ('019b76da-a800-7000-8100-000000000014', '019b76da-a800-7000-8100-00000000000b', 'Standard', 100000, 500)
) AS seed(id, showtime, name, price, total_qty)
ON CONFLICT DO NOTHING;

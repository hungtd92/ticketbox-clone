INSERT INTO inventory.bookable_showtimes (showtime_id)
VALUES ('019b76da-a800-7000-8000-000000000041'),
       ('019b76da-a800-7000-8000-000000000042'),
       ('019b76da-a800-7000-8000-000000000043'),
       ('019b76da-a800-7000-8000-000000000044')
ON CONFLICT DO NOTHING;

INSERT INTO inventory.bookable_showtimes (showtime_id, queue_required)
VALUES ('019b76da-a800-7000-8000-000000000046', true)
ON CONFLICT DO NOTHING;

INSERT INTO inventory.ticket_types (
    id, showtime_id, name, price, total_qty, max_per_order, sale_starts_at, sale_ends_at
)
SELECT id::uuid, showtime_id::uuid, name, price, total_qty, max_per_order,
       now() - interval '1 day', now() + days * interval '1 day' - interval '1 hour'
FROM (VALUES
    ('019b76da-a800-7000-8000-000000000051', '019b76da-a800-7000-8000-000000000041', 'Phổ thông', 350000, 150, 6, 30),
    ('019b76da-a800-7000-8000-000000000052', '019b76da-a800-7000-8000-000000000041', 'VIP', 800000, 3, 3, 30),
    ('019b76da-a800-7000-8000-000000000053', '019b76da-a800-7000-8000-000000000042', 'Phổ thông', 350000, 120, 6, 31),
    ('019b76da-a800-7000-8000-000000000054', '019b76da-a800-7000-8000-000000000043', 'Hạng A', 500000, 100, 4, 40),
    ('019b76da-a800-7000-8000-000000000055', '019b76da-a800-7000-8000-000000000044', 'Tham dự', 250000, 80, 4, 45),
    ('019b76da-a800-7000-8000-000000000056', '019b76da-a800-7000-8000-000000000046', 'Hạng A', 500000, 100, 4, 41)
) AS seed(id, showtime_id, name, price, total_qty, max_per_order, days)
ON CONFLICT DO NOTHING;

INSERT INTO inventory.holds (id, request_id, user_id, showtime_id, items, status, expires_at, created_at)
VALUES ('019b76da-a800-7000-8000-000000000056', 'inventory-seed-released',
        '019b76da-a800-7000-8000-000000000002', '019b76da-a800-7000-8000-000000000041',
        '[{"ticketTypeId": "019b76da-a800-7000-8000-000000000051", "qty": 1}]', 'released',
        now() - interval '1 day', now() - interval '1 day 10 minutes')
ON CONFLICT DO NOTHING;

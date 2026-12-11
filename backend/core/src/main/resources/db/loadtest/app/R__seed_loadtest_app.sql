INSERT INTO app.users (id, email, name, role)
SELECT ('019b76da-a800-7000-8000-' || lpad(n::text, 12, '0'))::uuid,
       'buyer' || n || '@loadtest.invalid', 'Buyer ' || n, 'buyer'
FROM generate_series(1, 20000) AS n
ON CONFLICT DO NOTHING;

INSERT INTO app.users (id, email, name, role)
VALUES ('019b76da-a800-7000-8100-000000000001', 'organizer@loadtest.invalid', 'Loadtest BTC', 'organizer')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizers (id, name, status)
VALUES ('019b76da-a800-7000-8100-000000000002', 'Loadtest BTC', 'approved')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizer_members (organizer_id, user_id, role)
VALUES ('019b76da-a800-7000-8100-000000000002', '019b76da-a800-7000-8100-000000000001', 'owner')
ON CONFLICT DO NOTHING;

INSERT INTO app.venues (id, name, address, city)
VALUES ('019b76da-a800-7000-8100-000000000003', 'Loadtest venue', 'Loadtest', 'Hà Nội')
ON CONFLICT DO NOTHING;

INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES ('019b76da-a800-7000-8100-000000000004', '019b76da-a800-7000-8100-000000000002',
        'loadtest', 'Loadtest event', 'music', 'M4.4 baseline', 'published')
ON CONFLICT DO NOTHING;

INSERT INTO app.showtimes (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
SELECT id::uuid, '019b76da-a800-7000-8100-000000000004', '019b76da-a800-7000-8100-000000000003',
       now() + interval '30 days', now() + interval '30 days 2 hours',
       now() - interval '1 day', now() + interval '29 days', queued
FROM (VALUES ('019b76da-a800-7000-8100-00000000000a', true),
             ('019b76da-a800-7000-8100-00000000000b', false)) AS show(id, queued)
ON CONFLICT DO NOTHING;

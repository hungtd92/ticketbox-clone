-- UUID suất diễn cho seed hạng vé M2.1
-- Nhạc sống: 019b76da-a800-7000-8000-000000000041, 019b76da-a800-7000-8000-000000000042
-- Kịch nói:  019b76da-a800-7000-8000-000000000043
-- Hội thảo:  019b76da-a800-7000-8000-000000000044
INSERT INTO app.users (id, email, name, role)
VALUES
    ('019b76da-a800-7000-8000-000000000001', 'admin@vehub.local', 'Quản trị VéHub', 'admin'),
    ('019b76da-a800-7000-8000-000000000002', 'buyer@vehub.local', 'Khách VéHub', 'buyer'),
    ('019b76da-a800-7000-8000-000000000003', 'organizer@vehub.local', 'Ban tổ chức VéHub', 'organizer')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizers (id, name, status)
VALUES ('019b76da-a800-7000-8000-000000000010', 'VéHub Live', 'approved')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizer_members (organizer_id, user_id, role)
VALUES ('019b76da-a800-7000-8000-000000000010', '019b76da-a800-7000-8000-000000000003', 'owner')
ON CONFLICT DO NOTHING;

INSERT INTO app.users (id, email, name, role)
VALUES ('019b76da-a800-7000-8000-000000000005', 'staff@vehub.local', 'Nhân viên VéHub', 'staff')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizer_members (organizer_id, user_id, role)
VALUES ('019b76da-a800-7000-8000-000000000010', '019b76da-a800-7000-8000-000000000005', 'staff')
ON CONFLICT DO NOTHING;

INSERT INTO app.venues (id, name, address, city)
VALUES
    ('019b76da-a800-7000-8000-000000000021', 'Nhà hát Thành phố', '7 Công trường Lam Sơn', 'TP. Hồ Chí Minh'),
    ('019b76da-a800-7000-8000-000000000022', 'Trung tâm Hội nghị', '2 Hoa Lư', 'Hà Nội')
ON CONFLICT DO NOTHING;

INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES
    ('019b76da-a800-7000-8000-000000000031', '019b76da-a800-7000-8000-000000000010', 'dem-nhac-song', 'Đêm nhạc sống', 'Nhạc sống', 'Đêm nhạc acoustic cùng các nghệ sĩ độc lập.', 'published'),
    ('019b76da-a800-7000-8000-000000000032', '019b76da-a800-7000-8000-000000000010', 'kich-noi-san-khau', 'Kịch nói sân khấu', 'Kịch nói', 'Một buổi tối dành cho những câu chuyện sân khấu.', 'published'),
    ('019b76da-a800-7000-8000-000000000033', '019b76da-a800-7000-8000-000000000010', 'hoi-thao-sang-tao', 'Hội thảo sáng tạo', 'Hội thảo', 'Gặp gỡ và chia sẻ kinh nghiệm trong ngành sáng tạo.', 'published')
ON CONFLICT DO NOTHING;

INSERT INTO app.showtimes (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
SELECT id::uuid, event_id::uuid, venue_id::uuid,
       now() + days * interval '1 day', now() + days * interval '1 day' + interval '2 hours',
       now() - interval '1 day', now() + days * interval '1 day' - interval '1 hour', false
FROM (VALUES
    ('019b76da-a800-7000-8000-000000000041', '019b76da-a800-7000-8000-000000000031', '019b76da-a800-7000-8000-000000000021', 30),
    ('019b76da-a800-7000-8000-000000000042', '019b76da-a800-7000-8000-000000000031', '019b76da-a800-7000-8000-000000000021', 31),
    ('019b76da-a800-7000-8000-000000000043', '019b76da-a800-7000-8000-000000000032', '019b76da-a800-7000-8000-000000000021', 40),
    ('019b76da-a800-7000-8000-000000000044', '019b76da-a800-7000-8000-000000000033', '019b76da-a800-7000-8000-000000000022', 50)
) AS seed(id, event_id, venue_id, days)
ON CONFLICT DO NOTHING;

INSERT INTO app.showtimes (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
VALUES ('019b76da-a800-7000-8000-000000000046', '019b76da-a800-7000-8000-000000000032',
        '019b76da-a800-7000-8000-000000000021', now() + interval '41 days',
        now() + interval '41 days 2 hours', now() - interval '1 day',
        now() + interval '40 days 23 hours', true)
ON CONFLICT DO NOTHING;

INSERT INTO app.users (id, email, name, role)
VALUES ('019b76da-a800-7000-8000-000000000004', 'pending@vehub.local', 'BTC Sân Khấu Mới', 'organizer')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizers (id, name, status)
VALUES ('019b76da-a800-7000-8000-000000000011', 'Sân Khấu Mới', 'pending')
ON CONFLICT DO NOTHING;

INSERT INTO app.organizer_members (organizer_id, user_id, role)
VALUES ('019b76da-a800-7000-8000-000000000011', '019b76da-a800-7000-8000-000000000004', 'owner')
ON CONFLICT DO NOTHING;

INSERT INTO app.events (id, organizer_id, slug, title, category, description, status)
VALUES ('019b76da-a800-7000-8000-000000000034', '019b76da-a800-7000-8000-000000000010',
        'dem-nhac-mua-dong', 'Đêm nhạc mùa đông', 'Nhạc sống', 'Đêm nhạc của VéHub Live.', 'review')
ON CONFLICT DO NOTHING;

INSERT INTO app.showtimes (id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled)
VALUES ('019b76da-a800-7000-8000-000000000045', '019b76da-a800-7000-8000-000000000034',
        '019b76da-a800-7000-8000-000000000021', now() + interval '60 days',
        now() + interval '60 days 2 hours', now() - interval '1 day',
        now() + interval '59 days', false)
ON CONFLICT DO NOTHING;

INSERT INTO app.audit_logs (id, source_event_id, actor_user_id, action, target_type, target_id, created_at)
VALUES ('019b76da-a800-7000-8000-000000000051', '019b76da-a800-7000-8000-000000000052',
        '019b76da-a800-7000-8000-000000000001', 'approve', 'organizer',
        '019b76da-a800-7000-8000-000000000010', now())
ON CONFLICT DO NOTHING;

-- Lần thanh toán thất bại của một đơn đã hủy. Không thay đổi tồn kho.
INSERT INTO app.orders (id, user_id, showtime_id, hold_id, status, subtotal, discount, fee,
                        total, expires_at, idempotency_key, created_at, updated_at)
VALUES ('019b76da-a800-7000-8000-000000000091', '019b76da-a800-7000-8000-000000000002',
        '019b76da-a800-7000-8000-000000000041', '019b76da-a800-7000-8000-000000000092',
        'cancelled', 150000, 0, 0, 150000, '2026-01-01T00:10:00Z', 'seed-mock-payment',
        '2026-01-01T00:00:00Z', '2026-01-01T00:02:00Z')
ON CONFLICT DO NOTHING;

INSERT INTO app.payments (id, order_id, provider, provider_txn_id, amount, status, occurred_at)
VALUES ('019b76da-a800-7000-8000-000000000093', '019b76da-a800-7000-8000-000000000091',
        'mock', 'seed-mock-failed', 150000, 'FAILED', '2026-01-01T00:01:00Z')
ON CONFLICT DO NOTHING;

INSERT INTO app.order_failed_payments (payment_id, order_id)
VALUES ('019b76da-a800-7000-8000-000000000093', '019b76da-a800-7000-8000-000000000091')
ON CONFLICT DO NOTHING;

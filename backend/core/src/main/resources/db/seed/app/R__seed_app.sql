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

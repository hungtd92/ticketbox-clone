INSERT INTO app.users (id, email, name, role)
VALUES
    ('019b76da-a800-7000-8000-000000000001', 'admin@vehub.local', 'Quản trị VéHub', 'admin'),
    ('019b76da-a800-7000-8000-000000000002', 'buyer@vehub.local', 'Khách VéHub', 'buyer')
ON CONFLICT DO NOTHING;

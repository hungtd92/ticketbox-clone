# Ticketbox Clone

Monorepo cho hệ thống bán vé sự kiện. M0.1 cung cấp hạ tầng phát triển local. Tiến độ và phạm vi từng milestone nằm trong [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).

## Chạy local

Cần Docker đang chạy, Docker Compose v2 và Go Task.

```bash
cp .env.example .env
task dev
task test
```

PostgreSQL dùng cổng `5432`, Redis dùng `6379`, Mailpit nhận SMTP tại `127.0.0.1:1025` và có giao diện tại <http://127.0.0.1:8025>. Các cổng chỉ mở trên loopback.

Meilisearch (`7700`) và MinIO (API `9000`, console `9001`) bật theo profile. Dùng `COMPOSE_PROFILES=search,storage task dev` để bật cả hai, hoặc đặt `COMPOSE_PROFILES` trong `.env` để bật cho mọi lệnh `task`.

`task lint` kiểm tra cấu hình Compose. `task gen` báo trạng thái chờ contract ở M0.3.

Để dừng các dịch vụ và giữ dữ liệu, chạy `docker compose --profile "*" -f infra/docker-compose.yml down` từ thư mục gốc.

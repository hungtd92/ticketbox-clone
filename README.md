# Ticketbox Clone

Monorepo cho hệ thống bán vé sự kiện. Tiến độ và phạm vi từng milestone nằm trong [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).

## Chạy local

Cần Java 21, Docker đang chạy, Docker Compose v2 và Go Task. Gradle Wrapper tải Gradle ở lần chạy đầu tiên.

```bash
cp .env.example .env
task dev
```

Từ terminal khác, chạy `curl -fsS http://127.0.0.1:8080/actuator/health` để kiểm tra backend. Khi PostgreSQL và Redis sẵn sàng, endpoint trả `{"status":"UP"}`.

PostgreSQL dùng cổng `5432`, Redis dùng `6379`, Mailpit nhận SMTP tại `127.0.0.1:1025` và có giao diện tại <http://127.0.0.1:8025>. Các cổng chỉ mở trên loopback.

Meilisearch (`7700`) và MinIO (API `9000`, console `9001`) bật theo profile. Dùng `COMPOSE_PROFILES=search,storage task infra:up` để bật cả hai, hoặc đặt `COMPOSE_PROFILES` trong `.env` để bật cho mọi lệnh `task`.

`task lint` kiểm tra cấu hình Compose và định dạng Java. `task test:unit` chạy không cần Docker. `task test:integration` dùng Testcontainers để chạy với PostgreSQL và Redis riêng. `task gen` báo trạng thái chờ contract ở M0.3.

Để dừng các dịch vụ và giữ dữ liệu, chạy `task infra:down` từ thư mục gốc.

# ADR-009 · Turnstile và giới hạn tần suất bằng Redis

**Ngày** 2026-12-10

OTP request và queue join dùng Turnstile. Chế độ `cloudflare` xác minh qua siteverify với `TURNSTILE_SECRET`. Chế độ `fake` chỉ nhận `dev-pass` và là mặc định của dev/test. Profile prod yêu cầu cấu hình chế độ rõ ràng. Cấu hình chế độ tương ứng cho backend qua `TICKETBOX_TURNSTILE_MODE` và cho server web qua `WEB_TURNSTILE_MODE`, `WEB_TURNSTILE_SITE_KEY`.

Rate limiter dùng kết nối Lettuce hiện có để chia sẻ hạn mức qua Redis. [ADR-011](ADR-011-atomic-redis-rate-limit.md) thay Bucket4j và gộp kiểm tra IP, user sau xác minh JWT. Chỉ đọc `X-Forwarded-For` khi IP kết nối thuộc `ticketbox.ratelimit.trusted-proxies` (mặc định là loopback). Đọc chuỗi từ phải sang trái và chọn địa chỉ đầu tiên nằm ngoài danh sách tin cậy.

Khi Redis hoặc siteverify gián đoạn, bộ lọc cho yêu cầu đi tiếp để lỗi phụ thuộc không làm ngừng đăng nhập hoặc mua vé. Cả hai trường hợp ghi cảnh báo và tăng bộ đếm Micrometer. Khi Cloudflare trả `success: false`, API trả 403. Kiểm tra nằm trước controller và ngoài transaction JDBC theo ADR-008.

Profile `loadtest` tăng các hạn mức và dùng Turnstile fake. Playwright dùng backend dev đã seed. Khởi động backend với hạn mức E2E trên dòng lệnh để nhiều lượt chạy dùng chung IP:

```bash
TICKETBOX_HOLD_TTL=20s TICKETBOX_QUEUE_ADMIT_SCHEDULER_ENABLED=false \
TICKETBOX_TURNSTILE_MODE=fake WEB_TURNSTILE_MODE=fake \
TICKETBOX_RATELIMIT_OTP_REQUEST_IP=1000 TICKETBOX_RATELIMIT_OTP_VERIFY_IP=1000 \
TICKETBOX_RATELIMIT_QUEUE_JOIN_IP=1000 TICKETBOX_RATELIMIT_QUEUE_JOIN_USER=1000 \
TICKETBOX_RATELIMIT_QUEUE_STATUS_IP=5000 TICKETBOX_RATELIMIT_QUEUE_STATUS_USER=1000 \
TICKETBOX_RATELIMIT_HOLDS_USER=1000 TICKETBOX_RATELIMIT_ORDERS_USER=1000 \
TICKETBOX_RATELIMIT_DEFAULT_IP=5000 task dev
```

# PM-007 · Redis dừng thì `POST /holds` treo 7,7 giây rồi trả 500

- **Ngày phát hiện:** 2026-12-10 · **Milestone:** M4.4 · **Mức độ:** Cao · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Kịch bản chaos smoke (dừng Redis 30 giây trong lúc booking)

## Tóm tắt
Khi Redis không phản hồi, giữ chỗ treo khoảng 7,7 giây rồi trả HTTP 500 không có Problem mô tả. Join và poll hàng đợi cũng treo khoảng 6,1 giây.

## Ảnh hưởng
Người mua thấy trang quay vòng lâu rồi báo lỗi chung chung. Lúc mở bán, các request treo chiếm thread và kết nối, làm suy giảm cả những phần không cần Redis.

## Nguyên nhân gốc
- Timeout mặc định của Lettuce dài.
- Lỗi kết nối/timeout Redis không được ánh xạ sang Problem nên rơi vào 500 mặc định.

## Cách sửa
- Timeout Redis: lệnh 400 ms, kết nối 1 giây (biến môi trường).
- `ProblemDetailsAdvice` ánh xạ lỗi kết nối/timeout Redis thành `503 service_unavailable`, `Retry-After: 5`, `retryAfterSeconds`.
- Web và PWA hiển thị "Hệ thống đang bận, vui lòng thử lại sau N giây". Rate limit vẫn fail-open (ADR-009). Giữ chỗ vẫn bị từ chối khi không có Redis.

## Phòng ngừa
- IT: pause Redis → hold trả 503 dưới 2 giây; phục hồi → giữ chỗ được; không oversell.
- `chaos-redis.js` kiểm tra 503 Problem và p95 < 2 giây.

## Bài học
- Mọi phụ thuộc mạng cần timeout ngắn có chủ đích, không dùng mặc định.
- Lỗi hạ tầng cũng phải có `code` ổn định để client xử lý.
- Còn tồn đọng: p95 khi Redis dừng là 1,81 giây vì một request chạm Redis nhiều lần nối tiếp (rate limit, idempotency, Lua), mỗi lần chờ hết timeout. Hướng tiếp: circuit breaker (ghi trong baseline). Phương án giữ chỗ chỉ dùng Postgres khi Redis dừng được ghi lại kèm đánh đổi, chưa làm.

## Liên kết
Nhánh `m4.4-load-test`; `docs/loadtest/baseline.md` (Chaos Redis); ADR-009.

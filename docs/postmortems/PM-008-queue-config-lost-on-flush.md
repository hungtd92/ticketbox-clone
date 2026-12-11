# PM-008 · Redis mất dữ liệu thì phòng chờ đóng bán vô thời hạn

- **Ngày phát hiện:** 2026-12-11 · **Milestone:** M4.1 (gây ra), M4.4 (phát hiện) · **Mức độ:** Cao · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Kịch bản chaos flush (`FLUSHDB` Redis trong lúc booking)

## Tóm tắt
Sau khi Redis mất dữ liệu, tồn kho được dựng lại từ Postgres trong 10 giây, nhưng cấu hình phòng chờ thì không. `join` trả `409 queue_not_open`, trong khi Inventory vẫn đòi `queueToken` cho suất đó.

## Ảnh hưởng
Trước bản sửa, suất có hàng đợi không bán được cho tới khi catalog đồng bộ lại cấu hình, khi backend khởi động hoặc khi sự kiện được duyệt. Người đang chờ mất vị trí và nhận `404 queue_not_found`. Người đã được cấp lượt vẫn giữ chỗ được bằng `queueToken` còn hạn.

## Nguyên nhân gốc
Thiết kế M4.1 coi toàn bộ dữ liệu hàng đợi là tạm và chỉ lưu Redis, gộp chung **cấu hình** (bền, cần khôi phục) với **vị trí chờ** (tạm, chấp nhận mất). Inventory đã có mẫu đúng (DB là nguồn sự thật, Redis là bản sao, job đối soát) nhưng queue không làm theo.

## Cách sửa
- Module Queue lưu cấu hình suất trong bảng PostgreSQL `queue.showtime_queue_config`. `QueuePort.configureShowtime` upsert idempotent bằng jOOQ trước khi cập nhật Redis.
- `QueueConfigReconcileJob` chạy mỗi 30 giây với lease Redis theo ADR-008. Job đọc PostgreSQL để dựng lại cấu hình và tập suất cho scheduler. Vị trí chờ chỉ lưu trong Redis và có thể mất khi flush.
- Khi poll nhận `404 queue_not_found`, web tự gửi yêu cầu vào lại hàng sau khi có xác minh Turnstile mới. Khi nhận `queueId` mới, web hiện “Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng”.

## Kết quả kiểm tra

Smoke `task load:chaos MODE=flush PROFILE=smoke` quan sát được `queueId` mới **24,041 giây** sau mốc flush, tính đến lần join thành công đầu tiên. Hai ID cũ trả `404 queue_not_found`. Cả 3 probe giữ chỗ trả `201`, gồm một probe dùng token cấp trước flush. Tồn kho Redis khớp PostgreSQL sau 20 giây và `task load:verify` xác nhận không oversell. [Baseline Chaos Redis](../loadtest/baseline.md#chaos-redis)

## Phòng ngừa
- IT: cấu hình → FLUSHDB → trong ≤ 30 giây join hoạt động lại; `queueToken` cũ vẫn giữ chỗ được; không oversell.
- Biến thể `task load:chaos MODE=flush` giữ trong bộ load test.

## Bài học
- Với mỗi dữ liệu trong Redis, hỏi: nếu mất thì dựng lại từ đâu? Không có câu trả lời thì phải có bản lưu bền.
- Tách dữ liệu cấu hình khỏi trạng thái tạm ngay từ thiết kế.
- Chaos "khởi động lại" (dữ liệu còn nhờ AOF) khác chaos "mất dữ liệu"; cần thử cả hai.

## Liên kết
- [Baseline Chaos Redis](../loadtest/baseline.md#chaos-redis)
- [Kiến trúc luồng mua vé](../../ARCHITECTURE.md#5-luồng-mua-vé-kỹ-thuật)
- [ADR-008 về lease Redis](../adr/ADR-008-jdbc-boundaries-and-redis-leases.md)

# PM-008 · Redis mất dữ liệu thì phòng chờ đóng bán vô thời hạn

- **Ngày phát hiện:** 2026-12-11 · **Milestone:** M4.1 (gây ra), M4.4 (phát hiện) · **Mức độ:** Cao · **Trạng thái:** Đang sửa
- **Phát hiện bằng:** Kịch bản chaos flush (`FLUSHDB` Redis trong lúc booking)

## Tóm tắt
Sau khi Redis mất dữ liệu, tồn kho được dựng lại từ Postgres trong 10 giây, nhưng cấu hình phòng chờ thì không. `join` trả `409 queue_not_open`, trong khi Inventory vẫn đòi `queueToken` cho suất đó.

## Ảnh hưởng
Suất có hàng đợi không bán được cho tới khi catalog đồng bộ lại cấu hình (chỉ xảy ra khi Admin duyệt). Nếu ra production: mất trắng đợt mở bán sau một sự cố Redis. Người đang chờ mất vị trí (`404 queue_not_found`); người đã được cấp lượt vẫn giữ chỗ được nhờ `queueToken` không lưu trạng thái.

## Nguyên nhân gốc
Thiết kế M4.1 coi toàn bộ dữ liệu hàng đợi là tạm và chỉ lưu Redis, gộp chung **cấu hình** (bền, cần khôi phục) với **vị trí chờ** (tạm, chấp nhận mất). Inventory đã có mẫu đúng (DB là nguồn sự thật, Redis là bản sao, job đối soát) nhưng queue không làm theo.

## Cách sửa (đang thực hiện)
- Bảng `queue.showtime_queue_config` trong schema của module queue; `configureShowtime` ghi bảng rồi ghi Redis.
- `QueueConfigReconcileJob` (30 giây, có lease) dựng lại cấu hình trong Redis từ bảng; không dựng lại vị trí chờ.
- Web: poll nhận `queue_not_found` thì tự join lại và báo "Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng".

## Phòng ngừa
- IT: cấu hình → FLUSHDB → trong ≤ 30 giây join hoạt động lại; `queueToken` cũ vẫn giữ chỗ được; không oversell.
- Biến thể `task load:chaos MODE=flush` giữ trong bộ load test.

## Bài học
- Với mỗi dữ liệu trong Redis, hỏi: nếu mất thì dựng lại từ đâu? Không có câu trả lời thì phải có bản lưu bền.
- Tách dữ liệu cấu hình khỏi trạng thái tạm ngay từ thiết kế.
- Chaos "khởi động lại" (dữ liệu còn nhờ AOF) khác chaos "mất dữ liệu"; cần thử cả hai.

## Liên kết
Nhánh `m4.4-load-test`; `docs/loadtest/baseline.md` (Chaos Redis flush); ARCHITECTURE.md mục queue (cập nhật cùng bản sửa).

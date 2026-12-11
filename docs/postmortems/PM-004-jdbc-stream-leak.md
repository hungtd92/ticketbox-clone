# PM-004 · Rò kết nối JDBC do `JdbcClient.stream()` không đóng

- **Ngày phát hiện:** 2026-12-09 · **Milestone:** xuất hiện từ M2.5, lộ rõ ở M2.8–M3.2 · **Mức độ:** Cao · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** `task dev` cạn pool (`total=20, active=20, idle=0, waiting=11`); Codex phải hạ JobRunr xuống 2 worker và tăng pool lên 40 mới chạy được E2E

## Tóm tắt
Mỗi lần mở trang Vé của tôi giữ lại một kết nối DB không trả về pool. Sau một lúc, toàn bộ request chờ kết nối và timeout.

## Ảnh hưởng
Nếu ra production: backend ngừng phục vụ sau một lượng truy cập nhất định, khởi động lại mới hết. Load test ở M4.4 sẽ vô nghĩa nếu không sửa.

## Nguyên nhân gốc
`TicketShowtimes.find()` gọi `JdbcClient.stream()` rồi thu thành map. Stream JDBC giữ kết nối mở cho tới khi stream được đóng, mà code không dùng `try-with-resources`. Triệu chứng ban đầu bị hiểu nhầm là "pool quá nhỏ"; tăng pool chỉ làm lỗi lộ chậm hơn.

## Cách sửa
- Đổi sang `JdbcClient.list()`.
- `spring.jpa.open-in-view: false`; `connection-timeout` 5 giây; `leak-detection-threshold` 10 giây cho dev và test.
- Cấu hình rõ JobRunr worker (mặc định 4) và Hikari pool (mặc định 20) qua biến môi trường.

## Phòng ngừa
- `JdbcPoolIT`: 100 request đồng thời cùng job quét hết hạn và đối soát trên pool 10, kiểm tra active về 0.
- Rà toàn bộ `.stream()`, `queryForStream`, `fetchStream`, `fetchLazy` của JDBC và jOOQ.

## Bài học
- Khi phải tăng tài nguyên mới chạy được, nghi rò rỉ trước khi nghi thiếu.
- Bật leak detection sớm ở dev; stack trace của Hikari chỉ thẳng dòng code giữ kết nối.
- API trả `Stream` từ DB là tài nguyên phải đóng.

## Liên kết
Nhánh `fix/db-pool-exhaustion`; ADR-008; Nhật ký `fix ·`.

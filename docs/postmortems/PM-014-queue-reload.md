# PM-014 · F3 sang checkout trong lúc tải lại phòng chờ

- **Ngày phát hiện:** 2026-12-21 · **Milestone:** D2 · **Mức độ:** Thấp · **Trạng thái:** Đã sửa

## Triệu chứng

Purchase E2E chờ 15 giây mà không tìm thấy vị trí sau reload. Trong run 50725332342, `error-context.md` đã hiện thông tin người nhận vé và thanh toán.

## Điều tra và nguyên nhân

- **Hạn mức.** Trace CI không có 429 hoặc 503. Khi lặp local với mặc định, lượt 11 gặp 429 ở yêu cầu OTP trước khi vào hàng. Đây là lỗi riêng khi dùng chung IP.
- **Tự động đến lượt.** Hai GET cùng URL queue bắt đầu lúc 04:07:46.757 và 04:07:47.135 UTC, đều trả 200. Trạng thái chuyển từ `waiting` (#1) sang `admitted` (#0), rồi POST holds trả 201 lúc 04:07:47.163. Scheduler chạy mỗi giây nên có thể cấp lượt giữa hai GET. CI thiếu cấu hình tắt scheduler trong ADR-009.
- **Mất phiên.** Sau reload trình duyệt đọc lại đúng queueId và tạo được hold cho vé đã chọn.
- **Hydration, polling và dữ liệu chung.** GET sau reload đã hoàn tất. UI chuyển sang checkout đúng trạng thái backend. F3 chạy riêng với buyer mới cũng tái hiện lỗi, không cần chạy sau purchase hay checkin.

## Cách sửa

Chỉ trong môi trường E2E, tắt scheduler và dùng hạn mức IP riêng cho các lượt lặp. F3 đợi phản hồi của cùng phiên trước và sau reload, kiểm tra trạng thái, vị trí API và số hiển thị rồi mới bấm mô phỏng đến lượt.

## Kiểm chứng

Với hạn mức IP E2E và scheduler bật, F3 đạt 19/20 và cả bộ đạt 2/3 lần. Sau khi tắt scheduler, F3 đạt 30/30. Một lượt riêng khi chạy lint đồng thời bị lỗi F4 (386 ms, ngưỡng 300 ms). Khi chạy riêng toàn bộ E2E, 5 lượt liên tiếp đạt 25/25 test. Checkin local dùng tạm cổng 3004 vì 3002 bận, proxy vẫn dùng 3003.

## Phòng ngừa

Giữ trace và video khi lỗi, lưu kết quả cùng báo cáo HTML trong 7 ngày. Khi chạy local, khởi động backend với biến môi trường E2E trước khi chạy Playwright.

## Bài học

Khi kiểm tra trạng thái tạm thời, test cần kiểm soát thời điểm chuyển trạng thái. Chờ lâu hơn không thể đưa người đã đến lượt trở lại hàng.

## Liên kết

[Run CI 50725332342](https://github.com/hungtd92/ticketbox-clone/actions/runs/50725332342) · [ADR-009](../adr/ADR-009-turnstile-and-redis-rate-limits.md)

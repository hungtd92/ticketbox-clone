# PM-013 · F4 không gửi được OTP khi đăng nhập nhân viên

- **Ngày phát hiện:** 2026-12-16 · **Milestone:** D2 · **Mức độ:** Cao · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** [Purchase E2E trên main](https://github.com/hungtd92/ticketbox-clone/actions/runs/49833897777)

## Tóm tắt
Playwright báo `page.waitForResponse: Test ended` ở bước OTP. Khi kiểm tra trực tiếp trang đăng nhập nhân viên, cả ba lượt D2 đều thiếu checkbox xác minh và nút Gửi mã bị vô hiệu hóa. Lỗi xảy ra trước khi tải manifest vé.

## Ảnh hưởng
Nhân viên không đăng nhập được ở bản build production. Trong môi trường dev, giá trị mặc định fake che mất lỗi.

## Nguyên nhân gốc
D2 chuyển Turnstile từ biến build-time sang React context. Web đã truyền cấu hình từ server nhưng checkin vẫn dùng context mặc định, vốn không bật fake trong production. Playwright đã bắt đầu đợi response OTP trước khi chọn checkbox nên lỗi lúc đóng trang che mất bước gây lỗi.

## Cách sửa
Root layout checkin render động và truyền mode cùng site key công khai cho Turnstile. Playwright xác nhận checkbox hiện trước khi chờ OTP. Không đổi backend, service worker, proxy hay ngưỡng AC4.

Đối chứng 072041f đăng nhập 3/3, một lượt vượt 300 ms. Sau sửa, lượt chạy đầu gặp giới hạn OTP/IP trên buyer sau nhiều lần thử. Chờ hồi hạn mức rồi chạy lại F4 đạt 3/3 với AC4 lần lượt 272,9 ms, 169,4 ms và 137,0 ms.

## Phòng ngừa
Chạy `task e2e -- checkin.spec.ts --repeat-each=3` trên bản standalone với cấu hình fake của E2E. Kiểm tra cả SW điều khiển trang, cache màn quét, quét sau khi reload offline và đồng bộ manifest khi trực tuyến. Giữ `LOCAL_API_PROXY=true` trên server test. Tài khoản staff dùng chung có thời gian chờ gửi lại OTP. Chạy nhiều bộ liên tiếp có thể chạm hạn mức IP.

## Bài học
Khi đổi cách cấu hình component dùng chung, kiểm tra từng app ở chế độ production. Đặt assertion cho điều kiện tạo request trước khi chờ response.

## Liên kết
[Đối chứng trước D2](https://github.com/hungtd92/ticketbox-clone/tree/072041f) · [Nhật ký](../../IMPLEMENTATION_PLAN.md) · [ADR-009](../adr/ADR-009-turnstile-and-redis-rate-limits.md)

# ADR-005 · Gửi email vé theo cơ chế at-least-once

**Ngày** 2026-12-08

**Trạng thái** Đã chấp nhận

Notification nhận `TicketsIssued` qua Spring Modulith, gửi qua Spring Mail và ghi `sent_notifications` sau khi SMTP trả về thành công. Lease Redis theo mã đơn tuần tự hóa các lượt gửi đồng thời. Chỉ đọc hoặc ghi dấu gửi trong các câu lệnh DB ngắn, giải phóng kết nối trong lúc gửi SMTP. Mỗi đơn dùng `Message-ID` cố định dạng `<tickets-{orderId}@vehub.local>`.

Event Publication Registry chạy lại lượt gửi còn dang dở. Nếu máy chủ SMTP đã nhận thư nhưng tiến trình chưa ghi nhận thành công, lượt chạy lại có thể gửi thêm một thư. Trang Vé của tôi là kênh chính để mở vé và QR.

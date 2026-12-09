# ADR-004 · Phát lại sự kiện tìm kiếm khi Meilisearch phục hồi

**Ngày** 2026-12-05

Catalog cập nhật Meilisearch sau commit qua Spring Modulith. Listener chỉ hoàn tất khi Meilisearch xác nhận tác vụ thành công. JobRunr lưu lịch trong Postgres và định kỳ yêu cầu Event Publication Registry phát lại sự kiện chưa hoàn tất khi Meilisearch hoạt động.

Tạo lại chỉ mục dùng một chỉ mục tạm và hoán đổi qua API Meilisearch sau khi nạp xong. Lease Redis tuần tự hóa thao tác tạo lại và cập nhật sự kiện giữa các instance backend. Backend gia hạn lease trước mỗi lần ghi Meilisearch và giải phóng kết nối JDBC trước khi chờ tác vụ Meilisearch. Sự kiện còn dang dở được phát lại nếu không lấy được lease. Dữ liệu đang phục vụ vẫn sẵn sàng trong lúc nạp.

# ADR-008 · Ranh giới JDBC và lease Redis cho I/O chậm

**Ngày** 2026-12-09

**Trạng thái** Đã chấp nhận

1. **Giải phóng kết nối JDBC trước khi gọi I/O chậm.** SMTP, MinIO, Meilisearch và các lời gọi HTTP ra ngoài chạy sau commit hoặc giữa các thao tác DB ngắn. Ví dụ, upload ảnh bìa chạy trước transaction kiểm tra lại trạng thái bản nháp và ghi URL.
2. **Dùng lease Redis để tuần tự hóa giữa các instance.** Email vé dùng khóa theo mã đơn, còn mọi thao tác ghi chỉ mục dùng chung khóa tìm kiếm. Redis cấp lease 5 phút bằng `SET NX` với token riêng. Tiến trình gia hạn lease trước khi gửi SMTP hoặc trước mỗi lần ghi Meilisearch. Khi kết thúc, Lua chỉ xóa khóa nếu token còn khớp. Nếu lease hết hạn giữa chừng, tiến trình khác có thể tiếp quản. Lần gia hạn tiếp theo của tiến trình cũ sẽ thất bại, còn I/O đã gửi có thể vẫn hoàn tất. Email có thể gửi trùng trước khi ghi dấu gửi thành công, phù hợp với [ADR-005](ADR-005-ticket-email-delivery.md).
3. **Chỉ đồng bộ JDBC khi có transaction thực.** `JdbcTransactionConfiguration` đặt `SYNCHRONIZATION_ON_ACTUAL_TRANSACTION` cho transaction manager JDBC. Các scope `NOT_SUPPORTED` và `NEVER` vì thế trả kết nối autocommit sau từng thao tác DB.

TTL 300 giây dài hơn các timeout đang áp dụng. SMTP có timeout kết nối, đọc và ghi 5 giây mỗi loại trong `application.yml`. SDK Meilisearch dùng mặc định OkHttp 10 giây mỗi loại cho kết nối, đọc và ghi, cùng ngưỡng chờ tác vụ 15 giây trong `SearchIndexer`. MinIO có timeout 10 giây cho mỗi lệnh API và webhook HTTP của mock payment có timeout 10 giây cho mỗi request. Timeout theo pha và ngưỡng chờ từng tác vụ không giới hạn tổng thời gian của một lượt gửi hoặc rebuild.

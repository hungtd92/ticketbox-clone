# PM-005 · Transaction giữ kết nối DB trong lúc gọi SMTP, MinIO, Meilisearch

- **Ngày phát hiện:** 2026-12-09 · **Milestone:** M1.4, M1.6, M2.5 (gây ra) · **Mức độ:** Trung bình · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Rà soát khi điều tra PM-004

## Tóm tắt
Một số luồng mở transaction (giữ kết nối DB) rồi chờ I/O chậm bên ngoài: gửi email OTP và email vé, tải ảnh lên MinIO, ghi chỉ mục Meilisearch.

## Ảnh hưởng
Lúc tải thấp không thấy. Khi tải cao hoặc dịch vụ ngoài chậm, mỗi lượt chờ SMTP vài giây giữ một kết nối suốt thời gian đó, dễ cạn pool giống PM-004.

## Nguyên nhân gốc
`@Transactional` đặt ở mức service bao cả phần gọi I/O; listener chạy trong ngữ cảnh còn đồng bộ transaction; đồng bộ JDBC giữ kết nối cả ở scope `NOT_SUPPORTED`/`NEVER`.

## Cách sửa
- OTP và email vé: gửi sau commit, SMTP chạy ngoài transaction. Email vé dùng lease Redis theo đơn, `Message-ID` cố định, chỉ ghi `sent_notifications` khi SMTP thành công (ADR-005).
- MinIO: tải lên ngoài transaction, sau đó transaction ngắn khoá và kiểm tra lại bản nháp rồi mới ghi URL; nếu bản nháp đã đổi thì dọn ảnh.
- Meilisearch: lease Redis tuần tự hoá ghi chỉ mục; gọi HTTP ngoài transaction.
- `JdbcTransactionConfiguration`: chỉ đồng bộ khi có transaction thực.

## Phòng ngừa
IT: SMTP lỗi được phát lại và chỉ một email; upload bị từ chối khi bản nháp đổi giữa chừng; hai lần rebuild chỉ mục không trùng. Quy tắc ghi trong ADR-008.

## Bài học
Transaction chỉ nên bao phần đọc/ghi DB. Mọi I/O mạng đặt trước hoặc sau, và thiết kế để chạy lại an toàn (idempotent).

## Liên kết
Nhánh `fix/db-pool-exhaustion`; ADR-008; ADR-005.

# PM-003 · Mã rút gọn `ORD-`/`HLD-` trùng do lấy đầu UUIDv7

- **Ngày phát hiện:** 2026-12-09 · **Milestone:** M2.10, M2.11 · **Mức độ:** Thấp · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Ảnh `e2e:screens` của dashboard BTC: nhiều đơn cùng hiện `ORD-01A25`

## Tóm tắt
Mã hiển thị rút gọn lấy 5 ký tự đầu của UUID, nên các đơn tạo gần nhau trùng mã.

## Ảnh hưởng
BTC và người mua không phân biệt được đơn/giữ chỗ trên giao diện. Không ảnh hưởng dữ liệu (API vẫn dùng UUID đầy đủ).

## Nguyên nhân gốc
Dự án dùng UUIDv7 (AGENTS.md mục 3). Phần đầu UUIDv7 là timestamp, phần ngẫu nhiên nằm ở cuối. Prompt M2.10/M2.11 chỉ định "5 ký tự đầu" mà không tính tới định dạng ID.

## Cách sửa
Hàm dùng chung `shortId(prefix, uuid)` trong `apps/web/lib`: lấy 6 ký tự hex **cuối**, viết hoa. UUID đầy đủ đặt trong `title`.

## Phòng ngừa
Vitest: hai UUIDv7 cùng mili-giây (chung tiền tố) cho ra mã khác nhau.

## Bài học
Rút gọn ID phải lấy phần có độ ngẫu nhiên. Biết định dạng ID (v4, v7, ULID…) trước khi cắt.

## Liên kết
Nhánh `m2.11-org-admin-login`; Nhật ký Phase 2b.

# ADR-006 Quyền truy cập check-in

## Quyết định

Đặt `OrgCheckinController` trong `core/organizer`. `OrgAccessGuard` kiểm tra
thành viên owner, manager hoặc staff của BTC sở hữu mọi suất diễn trong yêu cầu
trước khi gọi `CheckinPort`. Port xử lý đăng ký vé, manifest và lượt quét,
độc lập với quyền thành viên.

## Việc mở

Phase 6 cần thiết kế cơ chế cấp và xác thực quyền theo suất diễn cho
`checkin-go`, bao gồm cách cập nhật quyền khi vai trò thành viên thay đổi.

# PM-015 · Contracts bị chặn khi tải công cụ lint nền tảng

- **Ngày phát hiện** 2026-12-22 · **Milestone** D3a · **Mức độ** Thấp · **Trạng thái** Đã sửa
- **Phát hiện bằng** GitHub Actions, job contracts

## Tóm tắt

Job dừng ở `task deps` khi GitHub giới hạn truy vấn metadata release ShellCheck v0.11.0 chưa xác thực.

## Ảnh hưởng

CI chưa chạy đến Buf và bước kiểm tra mã sinh. Ứng dụng đang chạy không bị ảnh hưởng.

## Nguyên nhân gốc

D3a thêm bộ công cụ lint hạ tầng vào bước chuẩn bị chung. Mỗi lần chạy Contracts đều phải tra GitHub API dù job chỉ cần các dependency cũ.

## Cách sửa

Khôi phục bốn bước của `task deps`. Chỉ `deploy:lint` phụ thuộc `deps:platform`. Trình tải dùng URL trực tiếp và SHA-256 trong manifest, kiểm tra cả cache, thử lại lỗi tạm thời và báo mã HTTP cùng URL.

## Phòng ngừa

Workflow Deploy lint tách cache theo hệ điều hành, CPU và hash manifest. Khi cập nhật công cụ, thay URL và checksum cùng lúc. Dùng `task --dry deps` để kiểm tra Contracts không kéo thêm công cụ nền tảng. Kiểm tra local đã bao gồm cache hợp lệ, lỗi HTTP giả lập và dữ liệu sai checksum.

## Bài học

Tách bước chuẩn bị theo công việc sử dụng để một dịch vụ tải gói gặp sự cố chỉ ảnh hưởng đúng job liên quan.

## Liên kết

[Manifest](../../scripts/dev/platform-deps.json) · [Deploy lint](../../.github/workflows/deploy-lint.yml) · [Nhật ký](../../IMPLEMENTATION_PLAN.md#nhật-ký)

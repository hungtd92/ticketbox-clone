# PM-016 · Bốn check inspect bị treo ở Expected

- **Ngày phát hiện** 2026-12-22 · **Milestone** D3a · **Mức độ** Thấp · **Trạng thái** Đã sửa
- **Phát hiện bằng** GitHub required checks trên PR D3a

## Tóm tắt

PR hạ tầng không khởi chạy Images. Bốn check inspect bắt buộc không có kết quả nên PR bị chặn merge.

## Nguyên nhân

Bộ lọc paths ở pull_request loại PR trước khi GitHub tạo job. Nếu đặt điều kiện ở cấp job inspect, GitHub cũng có thể bỏ qua bước tạo bốn lượt matrix.

## Cách sửa

Images nhận mọi PR. Job changes dùng chế độ lọc đầu vào image trong app-changes. Matrix giữ nguyên tên, chỉ chạy echo khi không có thay đổi liên quan. Push main vẫn lọc paths và cần bốn lượt inspect thành công.

## Phòng ngừa

Kiểm tra riêng PR chỉ sửa hạ tầng và PR sửa image. Cả hai đều cần bốn check đúng tên. PR sửa workflow Images phải chạy build, Trivy và SBOM. Giữ danh sách đầu vào image đồng bộ với paths của push main.

## Liên kết

[Images](../../.github/workflows/images.yml) · [Bộ lọc](../../.github/workflows/app-changes.yml) · [Nhật ký](../../IMPLEMENTATION_PLAN.md#nhật-ký)

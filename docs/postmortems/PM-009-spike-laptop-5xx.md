# PM-009 · Phản hồi 5xx trong baseline spike laptop

- **Ngày phát hiện:** 2026-12-11 · **Milestone:** M4.4 · **Mức độ:** Trung bình · **Trạng thái:** Đang sửa
- **Phát hiện bằng:** `task load SCENARIO=spike PROFILE=laptop`

## Tóm tắt

k6 ghi 635 phản hồi 5xx trong 143.880 request ở lượt đo 11:51:04–11:57:14 (UTC+7), SHA `31b2ba42d93d1226020c748d2c476f5c3bdc09a9`. Summary gộp mọi mã 5xx và thiếu nội dung phản hồi. Chưa xác định được có HTTP 500 thiếu mô tả hay không.

## Ảnh hưởng

Spike ghi nhận lỗi ở 1.638/4.950 lượt join và 112.532/138.930 lượt poll. Kiểm tra SQL trả 0 dòng oversell, đơn chuyển paid sai số lần và vé trùng. Các lượt baseline tiếp theo tạm dừng để xác minh điều kiện dừng.

## Nguyên nhân gốc

Chưa xác định. CPU hệ thống chạm 100% ở mẫu 11:51:35. Từ mẫu 11:52:05 bộ đếm rate-limit fail-open tăng, đồng thời log ghi timeout và cảnh báo Redis. Hikari pending bằng 0 trong snapshot. Bằng chứng hiện có chưa gắn được mỗi phản hồi 5xx với một mã HTTP hoặc nguyên nhân.

## Cách sửa

Chưa có thay đổi. Cần đối chiếu mã HTTP theo route trong cửa sổ đo và nội dung Problem của các phản hồi 500, nếu có.

## Phòng ngừa

Chờ xác định nguyên nhân và phân loại phản hồi.

## Bài học

Bộ đếm 5xx tổng hợp phát hiện lỗi dưới tải. Điều kiện dừng dựa trên HTTP 500 thiếu mô tả cần thêm mã HTTP và nội dung phản hồi.

## Liên kết

- [Baseline spike](../loadtest/baseline.md#spike)

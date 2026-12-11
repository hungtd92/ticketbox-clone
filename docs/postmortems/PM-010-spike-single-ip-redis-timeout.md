# PM-010 · Redis timeout khi poll trong spike laptop một IP

- **Ngày phát hiện** 2026-12-11 · **Milestone** M4.4 · **Mức độ** Trung bình · **Trạng thái** Đang sửa
- **Phát hiện bằng** `task load SCENARIO=spike PROFILE=laptop SINGLE_IP=true`

## Tóm tắt

Lượt đo trên SHA `f230df0344db18df851063df91c70d7097a4632e` ghi 1.049 HTTP 503 ở `GET /api/v1/queue/{queueId}` trong khoảng 22:20:18–22:20:20 (UTC+7). Counter k6 và backend khớp nhau. Cả 20 mẫu Problem có code `service_unavailable`, detail và `retryAfterSeconds` bằng 5.

## Ảnh hưởng

503 chiếm 0,213% trong 493.133 lượt poll. Kịch bản lỡ 1.867 mốc poll, có 0 timeout k6, 0 dropped iterations và 0 HTTP 500. AC10 PASS với p95 join 7,68 ms và 0 lỗi join. `task load:verify` PASS với 0 dòng oversell, 0 lần chuyển paid sai, 0 vé trùng và user dev 93 → 93. Lượt nhiều IP trên cùng SHA có 0 HTTP 503. Baseline dừng sau lượt một IP.

## Nguyên nhân gốc

Chưa xác định. Log backend lúc 22:20:18,379 (UTC+7) ghi `QueryTimeoutException: Redis command timed out` trong `QueueService.admit` qua Lettuce `EVALSHA`. Cùng đợt, rate limiter báo Redis không khả dụng và counter fail-open tăng 0 → 75. CPU hệ thống chạm 100% quanh đợt lỗi. Hikari pending và timeout đều bằng 0. Lượt này có 0 EVAL/request và 2,002 EVALSHA/request, trong khi lượt chẩn đoán PM-009 có 79,28 EVAL/request.

## Cách sửa

Đang điều tra. Giữ nguyên code, cấu hình, kịch bản và ngưỡng của baseline.

## Phòng ngừa

Cần đối chiếu tải Redis, tài nguyên theo tiến trình và các lần timeout Lettuce ở cùng cửa sổ. Một lượt với k6 trên máy riêng có thể giúp định lượng ảnh hưởng của CPU dùng chung.

## Bài học

Counter HTTP từ hai phía, log backend và số liệu CPU giúp phân biệt timeout k6 với một đợt 503 từ backend. CPU bão hòa cùng thời điểm chưa đủ để xác định tác nhân khiến lệnh Redis quá hạn.

## Liên kết

- [Baseline và danh sách hiện vật](../loadtest/baseline.md#sha-hiện-tại)
- [PM-009](PM-009-spike-laptop-5xx.md)
- [Nhật ký M4.4](../../IMPLEMENTATION_PLAN.md#nhật-ký)

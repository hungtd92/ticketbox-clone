# ADR-010 · Observability trên môi trường dev

**Ngày** 2026-12-10

Micrometer xuất metric tại `/actuator/prometheus` trên cổng management 8090. Prometheus đọc endpoint qua `host.docker.internal`. Cổng 8080 tiếp tục phục vụ API và `/healthz`. Mock payment hiện chỉ có `/health`.

Management mặc định bind `127.0.0.1`. Khi bật OpenTelemetry trên Linux, `task dev` lấy IPv4 của `docker0` làm `TICKETBOX_MANAGEMENT_ADDRESS` vì Docker Engine ánh xạ `host-gateway` tới địa chỉ bridge. Nếu thiếu `docker0`, dev giữ loopback và báo Prometheus không scrape được. Docker Desktop trên macOS và Windows dùng loopback. Management dùng địa chỉ cụ thể.

Java agent gửi trace và log qua OTLP tới Collector (4318 HTTP hoặc 4317 gRPC). Collector đẩy trace vào Tempo và gửi log qua OTLP HTTP vào Loki. Grafana dùng `trace_id` để mở trace từ log và tìm log của một span. Máy host truy cập Grafana (3030), Prometheus (9090), Loki (3100), Tempo (3200) và Collector (4317/4318) qua loopback.

Collector gom span theo trace ID và chờ 30 giây để quyết định gửi trace sang Tempo. Trace có span gốc là truy vấn `SELECT` trên bảng `app.jobrunr_*` hoặc tác vụ định kỳ của Ticketbox được bỏ khi các span nhận được không có trạng thái `ERROR`. Collector giữ mọi trace HTTP server và mọi trace có span `ERROR`. Các tác vụ định kỳ có tên riêng như `queue.admit`, `inventory.reconcile` và `inventory.refresh_availability`. Chạy lại backend với Java agent để agent nhận cấu hình tạo span cho các job đối soát và quét hold hết hạn của JobRunr.

Metric chỉ cho phép UUID ở nhãn `showtime` và `ticket_type`. Hai gauge metadata của suất và hạng vé được xuất theo kiểu Info của Prometheus để giữ hậu tố `_info` trong truy vấn dashboard. Log JSON dùng MDC `trace_id` và `span_id` do Java agent cung cấp, cùng cơ chế che dữ liệu cá nhân hiện có.

Chạy `task deps` một lần để tải và kiểm SHA-256 của agent. Đặt `GRAFANA_ADMIN_PASSWORD` trong môi trường và chạy `task obs:up`. Chạy `TICKETBOX_OTEL_ENABLED=true task dev` rồi chạy `task smoke` và `task obs:smoke` từ terminal khác với cùng biến bật agent. Mở dashboard Ticketbox tại `http://127.0.0.1:3030/d/ticketbox/ticketbox`. Chọn suất diễn và cửa sổ đo. Grafana cấp quyền Viewer cho truy cập ẩn danh.

## Đổi mật khẩu admin khi đã có volume

Grafana lấy `GRAFANA_ADMIN_PASSWORD` để tạo tài khoản admin khi khởi tạo cơ sở dữ liệu. Khi volume `grafana-data` đã tồn tại, đặt biến này thành mật khẩu mới trong môi trường, bảo đảm Grafana đang chạy và dùng CLI để cập nhật tài khoản trong cơ sở dữ liệu hiện có.

```bash
docker compose -f infra/docker-compose.observability.yml exec grafana \
  grafana cli --homepath /usr/share/grafana --config /etc/grafana/grafana.ini \
  admin reset-admin-password "${GRAFANA_ADMIN_PASSWORD:?GRAFANA_ADMIN_PASSWORD chưa đặt}"
```

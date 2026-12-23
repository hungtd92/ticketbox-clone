# Postmortem — Ticketbox Clone

Mỗi lỗi đáng kể phát hiện qua test, CI, load test hoặc khi chạy thử (không phải lỗi gõ nhầm trong lúc đang viết milestone) có một bản ghi ngắn ở đây. Mục đích là học: lỗi gì, vì sao, phát hiện thế nào, làm gì để không lặp lại.

- Tên file: `PM-<số>-<mô-tả-ngắn>.md`, số tăng dần, không dùng lại.
- Dài khoảng nửa trang. Viết sự thật, không đổ lỗi.
- Quyết định kiến trúc sinh ra từ lỗi ghi ở `docs/adr/`, postmortem chỉ trỏ tới.
- Trạng thái: `Đang sửa` · `Đã sửa` · `Chấp nhận` (biết lỗi, quyết định không sửa).

## Mục lục

| # | Lỗi | Phát hiện bằng | Mức độ | Trạng thái |
|---|---|---|---|---|
| [PM-001](PM-001-playwright-ubuntu-2604.md) | Playwright 1.58 không chạy trên runner Ubuntu 26.04 | CI e2e | Thấp | Đã sửa |
| [PM-002](PM-002-spotless-orderingit.md) | Spotless sót ở `OrderingIT` sau M2.7 | `task lint` ở M2.8 | Thấp | Đã sửa |
| [PM-003](PM-003-shortid-uuidv7-prefix.md) | Mã rút gọn `ORD-`/`HLD-` trùng do lấy đầu UUIDv7 | Ảnh `e2e:screens` | Thấp | Đã sửa |
| [PM-004](PM-004-jdbc-stream-leak.md) | Rò kết nối JDBC do `JdbcClient.stream()` không đóng | `task dev` cạn pool | Cao | Đã sửa |
| [PM-005](PM-005-slow-io-in-transaction.md) | Transaction giữ kết nối DB trong lúc gọi SMTP, MinIO, Meilisearch | Rà soát sau PM-004 | Trung bình | Đã sửa |
| [PM-006](PM-006-maven-central-429.md) | Maven Central trả 429 trên CI | CI contracts | Thấp | Đã sửa (chạy lại), có phương án dự phòng |
| [PM-007](PM-007-redis-down-hold-500.md) | Redis dừng thì `POST /holds` treo 7,7 giây rồi trả 500 | Chaos smoke M4.4 | Cao | Đã sửa |
| [PM-008](PM-008-queue-config-lost-on-flush.md) | Redis mất dữ liệu thì phòng chờ đóng bán vô thời hạn | Chaos flush M4.4 | Cao | Đã sửa |
| [PM-009](PM-009-spike-laptop-5xx.md) | Tranh chấp Bucket4j CAS gây quá tải Redis và HTTP 503 ở spike laptop | Baseline spike M4.4 | Trung bình | Đã sửa |
| [PM-010](PM-010-spike-single-ip-redis-timeout.md) | Spike laptop một IP trả 1.049 HTTP 503 cùng đợt Redis timeout | Baseline spike M4.4 | Trung bình | Chấp nhận (theo dõi) |
| [PM-011](PM-011-oidc-immutable-subject.md) | GitHub OIDC bị từ chối khi subject chứa ID | GitHub Actions D1 | Thấp | Đang sửa |
| [PM-012](PM-012-trivy-critical-images.md) | Trivy chặn cả bốn image sau merge D2 | CI Images | Thấp | Đã sửa |
| [PM-013](PM-013-checkin-turnstile-runtime.md) | Checkin thiếu cấu hình Turnstile runtime | Purchase E2E F4 | Cao | Đã sửa |
| [PM-014](PM-014-queue-reload.md) | Scheduler cấp lượt khi F3 tải lại phòng chờ | Purchase E2E F3 | Thấp | Đã sửa |
| [PM-015](PM-015-contracts-platform-deps.md) | Contracts bị chặn bởi GitHub API khi tải công cụ nền tảng | CI contracts | Thấp | Đã sửa |
| [PM-016](PM-016-images-required-checks.md) | Bốn check inspect treo ở Expected trên PR hạ tầng | Required checks D3a | Thấp | Đã sửa |
| [PM-017](PM-017-minio-images.md) | Quay từ chối pull image MinIO và mc | VPS staging D3b | Trung bình | Đang sửa |
| [PM-018](PM-018-actionlint.md) | Actionlint từ chối alias YAML trong workflow | Deploy lint D3c | Thấp | Đã sửa |

Mức độ: **Cao** = chặn bán vé, mất dữ liệu hoặc oversell nếu ra production · **Trung bình** = suy giảm khi tải cao · **Thấp** = chỉ ảnh hưởng dev/CI hoặc hiển thị.

## Mẫu

```markdown
# PM-XXX · <Tiêu đề>

- **Ngày phát hiện:** YYYY-MM-DD · **Milestone:** Mx.y · **Mức độ:** Cao/Trung bình/Thấp · **Trạng thái:** ...
- **Phát hiện bằng:** <test, CI, load test, chạy thử...>

## Tóm tắt
Một hai câu: chuyện gì xảy ra.

## Ảnh hưởng
Ai/cái gì bị ảnh hưởng, nếu ra production thì sao.

## Nguyên nhân gốc
Vì sao xảy ra. Đi tới nguyên nhân thật, không dừng ở triệu chứng.

## Cách sửa
Đã đổi gì (file, cấu hình).

## Phòng ngừa
Test, cấu hình, quy tắc đã thêm để lỗi không quay lại.

## Bài học
Điều rút ra, áp dụng được cho chỗ khác.

## Liên kết
Commit/PR, ADR, Nhật ký, baseline.
```

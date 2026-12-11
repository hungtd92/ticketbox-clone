# PM-009 · Phản hồi 5xx trong baseline spike laptop

- **Ngày phát hiện:** 2026-12-11 · **Milestone:** M4.4 · **Mức độ:** Trung bình · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** `task load SCENARIO=spike PROFILE=laptop`

## Tóm tắt

k6 ghi 635 phản hồi 5xx trong 143.880 request ở lượt đo 11:51:04–11:57:14 (UTC+7), SHA `31b2ba42d93d1226020c748d2c476f5c3bdc09a9`. Đối chiếu Prometheus xác nhận cả 635 đều là HTTP 503 ở `GET /api/v1/queue/{queueId}`. Không có HTTP 500 trong cửa sổ này.

## Ảnh hưởng

Spike ghi nhận lỗi ở 1.638/4.950 lượt join và 112.532/138.930 lượt poll. Kiểm tra SQL trả 0 dòng oversell, đơn chuyển paid sai số lần và vé trùng. Lượt chẩn đoán lặp lại AC10 FAIL và xác nhận `load:verify` PASS, user dev 93 → 93.

## Nguyên nhân gốc

Bộ giới hạn lưu lượng dùng GET rồi EVAL để cập nhật bucket Redis bằng CAS. Khi nhiều request cùng tranh một bucket, CAS thất bại khiến thư viện chạy lại cặp lệnh. Lượt chẩn đoán `spike-laptop-20261211T050507Z` ghi khoảng 10,69 triệu GET và 10,64 triệu EVAL trong 134.164 request k6. Hai bucket trên mỗi request chỉ cần tối đa 268.328 EVAL nếu mỗi bucket cập nhật thành công ngay lần đầu. Lưu lượng EVAL quan sát được cao gần 40 lần mốc đó, trong khi EVALSHA khoảng 30 nghìn. Đỉnh gộp các lệnh hoàn thành phía Lettuce là khoảng 95.933 lệnh/giây trong một khoảng scrape 5 giây. Đây là bằng chứng khuếch đại lệnh do tranh chấp ở rate limiter. k6 chạy trong một container và không gửi `X-Forwarded-For`, nên các VU tập trung vào một bucket IP cho join và một bucket IP cho status. Count hiện tại không tách lần thử lại theo bucket IP và bucket user.

| Giả thuyết | Kết luận và bằng chứng |
| --- | --- |
| (1) Join/status đọc PostgreSQL mỗi request sau PM-008 | Sai. Chuỗi request bên dưới chỉ chạm Redis. Hikari active tối đa 3/20, pending 0, timeout 0 trong lượt chẩn đoán. |
| (2) Hàng lệnh Redis dồn, timeout 400 ms dẫn đến 503 | Quá tải ở đường Redis và phản hồi 503 được xác nhận. Lúc 12:06:35, Lettuce ghi thời gian hoàn thành tối đa khoảng 875 ms cho GET/EVAL và 809 ms cho EVALSHA. Mẫu 503 đầu tiên phía server xuất hiện lúc 12:06:30. Profile dùng timeout lệnh 400 ms và Redis container không restart trong hai cửa sổ. Bộ xử lý 503 gộp lỗi timeout với lỗi kết nối, và nhãn `exception` của 503 là `none` sau khi Spring xử lý. Chưa định lượng được từng loại exception hoặc chứng minh timeout 400 ms quá ngắn khi hệ thống chạy bình thường. |
| (3) Cùng IP tạo tranh chấp Bucket4j CAS | Đúng về cấu trúc tải và khuếch đại CAS. Mức quy riêng cho bucket IP cần metric theo rule hoặc phép đối chứng nhiều IP. |
| (4) CPU máy bão hòa | Đúng theo mẫu CPU hệ thống. CPU đạt 100% lúc 11:51:35 ở lượt gốc và có 26/74 mẫu ở 100% trong lượt chẩn đoán, gồm cả một mẫu trước tải. CPU backend đạt 72,45%. k6, backend và Docker chia CPU, nên chưa quy riêng được thời gian CPU của Redis hoặc phần tác động của từng tiến trình. |

### Phân loại HTTP và timeout

| Bằng chứng | Lượt gốc | Lượt chẩn đoán |
| --- | --- | --- |
| k6 nhận 503 ở join / status | 0 / 635 | 0 / 10 |
| Backend ghi 503 ở join / status | 157 / 6.711 | 416 / 3.264 |
| `ticketbox_problem_total{code="service_unavailable"}` | 6.868 | 3.680 |
| k6 timeout request ở join / status, mã 1050 | 1.559 / 92.260 | 1.651 / 88.780 |
| k6 TCP connection refused ở join / status, mã 1212 | 79 / 19.637 | 95 / 23.549 |
| Fail-open Redis rate limiter | 59.635 | 17.653 |

Ở lượt gốc, tổng `service_unavailable` bằng đúng tổng 503 của backend. Summary và Prometheus phía k6 xác nhận 635 phản hồi k6 nhìn thấy đều là 503 status. Lượt chẩn đoán ghi trực tiếp cả 10 body đã lọc đều có code `service_unavailable`, detail và `retryAfterSeconds: 5`. Lượt gốc không có body lưu riêng để đối chiếu từng phản hồi. Số 503 của server lớn hơn số k6 nhận ở cả hai lượt, phù hợp với việc client đã hết thời gian chờ trước khi server trả lời.

Lượt chẩn đoán chạy 12:05:09–12:11:08 (UTC+7), SHA nền `ff6842ae155e2cb51bf8d47e2837deff615394a4` với thay đổi đo k6. P95 join 8.000,60 ms, lỗi join 35,27%, p95 status 8.000,17 ms, 191.186 mốc poll bị lỡ, 0 dropped iterations. P95 histogram phía backend theo cửa sổ 30 giây tăng từ khoảng 6–10 ms lúc đầu tới bucket 30 giây ở cả hai URI. 30 giây là giá trị ước lượng từ bucket cuối, không phải độ trễ chính xác của từng phản hồi. Có số lệnh và thời lượng Lettuce, còn snapshot không có chuỗi CPU container Redis.

Lượt kiểm chứng `spike-laptop-20261211T051547Z` chạy 12:15:49–12:21:58 (UTC+7) với đồng hồ k6 đo từ lúc phát request đến lúc nhận lỗi. Có 91.908 timeout (1.437 join và 90.471 status), p50/p95/p99 lần lượt 8.001/8.095/8.998 ms. k6 nhận 87 HTTP 503, tất cả ở status và mang code `service_unavailable`. File lỗi giữ 20 mẫu đầu, tất cả có detail. Backend ghi 21 HTTP 503 join và 10.593 HTTP 503 status, khớp tổng 10.614 `service_unavailable`. Không có HTTP 500. AC10 tiếp tục FAIL với p95 join 8.000,82 ms và lỗi join 30,61%. Lỡ 195.910 mốc poll, 0 dropped iterations. `load:verify` PASS, user dev 93 → 93.

### Thứ tự truy cập trong request trước bản sửa

Hai endpoint đi qua cùng chuỗi bảo vệ trước controller:

1. `RequestProtection.beforeAuthentication` lấy địa chỉ nguồn bằng `ClientIpResolver` và áp dụng bucket IP Redis riêng cho join hoặc status. Bucket4j Lettuce đọc `GET ratelimit:v1:<rule>:<IP>`, thử ghi nguyên tử qua `EVAL` và đọc lại, thử lại khi CAS thua. Khi hết quota, filter trả 429 và kết thúc request. Lỗi dependency được `RedisRateLimiter` bắt theo loại exception và có thể fail-open.
2. Spring Security kiểm tra chữ ký JWT, issuer, audience, claim và hạn dùng tại chỗ bằng `JwtIssuer`; dữ liệu xác thực đến từ token và khoá đã nạp lúc khởi động.
3. `RequestProtection.afterAuthorization` chạy bucket Redis thứ hai theo subject JWT, dùng cùng cơ chế GET/CAS trên một khóa riêng cho từng user và rule. Join sau đó gọi `FakeTurnstileVerifier` trong profile loadtest. Status đi thẳng vào controller sau bucket user.

**POST `/api/v1/showtimes/{showtimeId}/queue/join`**

4. Controller kiểm tra header `Idempotency-Key` theo contract và chuyển thành `requestId` trong `JoinRequest`. `QueueService.join` gọi Lua `queue_join.lua` qua Redis; service không sử dụng `requestId` để tra một kho idempotency riêng. Lua dùng ánh xạ user theo suất để trả lại lượt chờ còn hiệu lực hoặc tạo lượt mới.
5. Trong Lua, `HMGET config` đọc `enabled`, `starts`, `ends`, sau đó `GET` ánh xạ user. Nếu đã có lượt, `HMGET entry` rồi `ZRANK waiting` xác định trạng thái, có thể `HSET lastSeen` hoặc `ZREM` và đánh dấu hết hạn. Tạo lượt mới theo thứ tự `INCR sequence`, `ZADD waiting`, `HSET entry`, ba `PEXPIRE`, `SET` ánh xạ user, `SET` ánh xạ queue ID → suất và `ZRANK` để trả vị trí.

**GET `/api/v1/queue/{queueId}`**

4. `QueueService.status` gọi Redis `GET queue:lookup:<queueId>` để tìm suất, rồi gọi Lua `queue_status.lua`. Status không có thao tác idempotency riêng.
5. Lua `HMGET entry` để kiểm tra chủ sở hữu và trạng thái. Với lượt waiting, Lua gọi `ZRANK`, `HGET config.ends`, rồi `HGET config.enabled` nếu điều kiện trước đó cho phép. Có thể `ZREM` lượt hết hạn. Cuối đường đi hợp lệ là `HSET entry` cập nhật `lastSeen` và trạng thái. Với lượt admitted, backend ký queue JWT tại chỗ sau khi Lua trả về.

Cả hai đường request có **0 truy vấn PostgreSQL**. Join đọc cấu hình từ Redis Lua. Status chỉ đọc cấu hình Redis ở nhánh waiting. Sau PM-008, PostgreSQL là nguồn bền của cấu hình. `QueueConfiguration.configure` ghi DB, còn `QueueConfigReconcileJob` chạy mỗi 30 giây, lấy lease Redis, đọc DB và gọi Lua để dựng lại cấu hình Redis.

## Cách sửa

Thay Bucket4j-Redis bằng token bucket Lua dùng thời gian của Redis. Một lần thực thi kiểm tra chung các bucket IP và user, chỉ ghi khi tất cả còn quota. Giữ phản hồi 429, metric theo rule và fail-open khi Redis lỗi. Hạn mức IP cho queue join là 300/phút để tính đến CGNAT. Hạn mức user giữ 5/phút. [ADR-011](../adr/ADR-011-atomic-redis-rate-limit.md)

## Kết quả đo lại

Cả hai lượt spike laptop sau sửa đều PASS AC10 và `load:verify`. Mỗi lượt chạy 499.950 request, 0 lỗi join, 0 phản hồi 503, 0 timeout k6 và 0 mốc poll bị lỡ. Với nhiều IP, p95 join/status là 7,18/21,28 ms và Prometheus ghi 3 EVAL. Với một IP, p95 join/status là 6,23/8,25 ms và ghi 0 EVAL. Cả hai ghi khoảng 4.124 lệnh hoàn thành mỗi giây và 2,002 EVALSHA/request trên toàn backend, gồm cả limiter và Lua của phòng chờ. Đối chứng trước sửa ghi 79,28 EVAL/request. CPU hệ thống vẫn có mẫu 100% ở cả hai lượt. [Bảng đối chứng và hiện vật](../loadtest/baseline.md#đối-chứng-pm-009-sau-adr-011)

`task test:integration` PASS 99/99, gồm 10 test E12. Với Redis thật, 200 virtual thread tranh bucket IP có burst 3 cho đúng 3 lượt qua. Spy xác nhận một lần chạy script chứa cả bucket IP và user cho một request join. Các test khác xác nhận giữ nguyên quota IP khi bucket user hết, `Retry-After`, TTL và fail-open.

## Phòng ngừa

Spike ghi counter theo bước, HTTP status và Problem code, tách timeout phía client và lưu tối đa 20 mẫu đã loại trường nhạy cảm cho mỗi cặp HTTP status và code. Snapshot lưu chuỗi HTTP server theo URI, status và exception, p95 từng URI, Problem theo code, Hikari, CPU, Lettuce và fail-open. Hiện vật nằm trong `test-results/load/` với tiền tố `spike-laptop-20261211T050507Z` và `spike-laptop-20261211T051547Z`, gồm `-errors.json`, ba snapshot theo cửa sổ và kết quả SQL. File `spike-laptop-20261211T050507Z-prometheus-comparison.json` giữ các counter đối chiếu từ lượt gốc.

## Bài học

Bộ đếm 5xx tổng hợp phát hiện lỗi dưới tải. Điều kiện dừng dựa trên HTTP 500 thiếu mô tả cần thêm mã HTTP và nội dung phản hồi.

Một khoá Redis có thể trở thành điểm nghẽn do vòng lặp CAS, ngay cả khi mức quota đủ lớn cho mọi request. Khi đánh giá thay đổi limiter, đối chiếu số lệnh Redis trên mỗi request và dùng cả phép đo nhiều IP lẫn một IP dùng chung.

## Liên kết

- [Baseline spike](../loadtest/baseline.md#spike)

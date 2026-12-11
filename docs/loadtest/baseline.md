# Baseline tải M4.4

Dùng cùng cấu hình và cách tính dưới đây khi so sánh với Phase 6. Smoke xác nhận đường đi và bất biến trên bộ tải nhỏ.

## Tóm tắt

Spike laptop FAIL AC10. P95 join 8.000,71 ms, lỗi join 33,09% và lỡ 192.270 mốc poll.
`task load:verify` PASS, gồm AC7 với 0 dòng oversell. Database dev có 93 user trước và sau lượt đo.
Tạm dừng sau spike laptop vì k6 ghi 635 phản hồi 5xx và bằng chứng đã lưu chưa xác định được mã HTTP hoặc nội dung phản hồi.
Full chưa chạy. AC7, AC10, AC11, AC12 và các bất biến của full chưa có kết luận.

## Máy và cấu hình

| Thông số | Giá trị |
| --- | --- |
| CPU, RAM máy smoke | Apple M4 Pro, 12 lõi (8P + 4E), RAM 24 GB |
| Docker Desktop, CPU/RAM cấp cho VM | Docker Desktop 4.36.0, 12 vCPU, RAM cấu hình 10 GiB (Docker Engine báo 9,70 GiB) |
| Git SHA lúc chạy smoke | `ea366e5816a7a95eea0aeefddd20c28df312f6b1`, working tree có thay đổi M4.4 |
| Git SHA lúc chạy laptop | `31b2ba42d93d1226020c748d2c476f5c3bdc09a9`. Trước đo, working tree chỉ có tài liệu baseline chưa được theo dõi. |
| Thời gian đo laptop | Spike ngày 2026-12-11, 11:51:04–11:57:14 (UTC+7), k6 chạy 370,99 giây. |
| Docker Desktop lúc đo laptop | 4.36.0. VM có 12 vCPU, RAM cấu hình 10 GiB. Docker Engine báo 10.419.486.720 byte, tương đương 9,70 GiB. |
| SHA và thời gian đo full | Chưa chạy |
| Số user `ticketbox.app.users` | 93 trước khi chuẩn bị và 93 sau spike laptop. |
| DB và Redis | `ticketbox_load`, Redis DB 1 |
| Hikari pool / JobRunr worker | 20 / 4 mặc định |
| Redis command / connect timeout sau bản sửa | 400 ms / 1 giây |
| Cấp lượt / hold TTL / đối soát | 200 lượt/giây / 60 giây / 30 giây |
| Lấy mẫu OTel | 10% trace gốc, lấy mẫu theo parent cho span con |
| Token | 20.000 buyer, hết hạn sau 2 giờ, audience riêng `vehub-loadtest` |

## Cách chạy và ghi nhận

Chạy `task infra:up` và `task obs:up`. Trước mỗi phép đo độc lập, dừng `task load:up` đang chạy, rồi chạy `task load:reset` và `task load:prepare PROFILE=<profile>`. Khởi động `task load:up` ở terminal khác, đợi backend và mock-payment sẵn sàng. Sau phép đo chạy `task load:verify`. Có thể chạy liên tiếp các smoke trên cùng fixture để kiểm tra nhanh, nhưng phải reset trước mỗi phép đo baseline.

| Profile | Buyer dùng trong queue | Vé suất (a) | Vé suất (b) | Join / poll |
| --- | ---: | ---: | ---: | --- |
| smoke | 50 | 5.000 | 500 | 10 giây / 12 giây |
| laptop | 5.000 | 1.250 | 500 | 60 giây / 300 giây |
| full | 20.000 | 5.000 | 500 | 60 giây / 300 giây |

Executor `ramping-arrival-rate` khởi chạy 400 nhóm trong 60 giây ở full. Mỗi nhóm gồm 50 buyer. VU giãn các lượt join trong nhóm, tương đương khoảng 333 request join/giây trước khi bão hòa. Từng buyer có JWT và lịch poll riêng, cách 3 giây giữa các mốc. Spike tiếp tục poll sau khi được cấp lượt. Booking thay poll bằng giữ chỗ và thanh toán khi buyer được cấp lượt. k6 tái sử dụng kết nối và cùng tài nguyên máy với backend, do đó mô phỏng lưu lượng request theo người dùng, không đo chi phí duy trì 20.000 kết nối riêng. Khi máy bão hòa, ghi VU tối đa, request/giây, `dropped_iterations` và số mốc poll bị lỡ. Giữ cấu hình profile ở mức đã công bố.

```bash
task load SCENARIO=spike PROFILE=full
task load SCENARIO=booking PROFILE=full
task load SCENARIO=webhook PROFILE=full
task load:chaos PROFILE=full
```

Thay `full` bằng `laptop` để đo ở mức tải 1/4. Webhook storm tạo 500 đơn ở full, 120 ở laptop và 10 ở smoke. Kịch bản gửi 3–5 bản giống nhau đồng thời cho mỗi đơn, thêm số webhook sai chữ ký bằng 10% số lượt gửi hợp lệ. Chaos dùng luồng booking, dừng Redis ở giây 60 và bật lại sau 30 giây. Smoke dùng mốc 6 và 8 giây để kiểm tra đường đi. Redis Compose lưu AOF nên cần ghi nhận kết quả poll sau restart để xác định trạng thái hàng đợi còn hay mất.

Các summary JSON, kết quả SQL và snapshot Prometheus nằm trong `test-results/load/`. Smoke ban đầu chạy ngày 2026-12-10 từ 23:49 đến 23:55 (UTC+7). Chaos được đo lại ngày 2026-12-11 lúc 00:18 (UTC+7). Các số thời gian trong bảng dùng ms. VU là đỉnh mẫu k6 nếu có, riêng storm ghi số VU đã chạy vì đợt tải kết thúc trước mẫu gauge định kỳ. `med` là p50. Khoảng từ thanh toán tới có vé tính từ lúc gửi request thanh toán đến lần poll đầu thấy đủ vé, gồm độ phân giải poll 3 giây. Tỷ lệ lỗi theo bước ghi cả lỗi nghiệp vụ như hết vé. Chỉ ngưỡng join và hold lấy từ SPEC. Spike còn có yêu cầu không 5xx. Kiểm tra bất biến tách khỏi các phép đo độ trễ.

## Spike

| Profile | VU tối đa / RPS | p50 / p95 / p99 join và status | Lỗi join / status / 5xx | Cấp lượt thực tế / cấu hình | AC10 / load:verify |
| --- | --- | --- | --- | --- | --- |
| smoke | 9 / 12,61 | Join 15,60 / 23,80 / 82,67. Status 13,91 / 31,09 / 101,29 | Join 0/50, status 0/200, 5xx 0 | 50 lượt. Đỉnh đo theo cửa sổ scrape 5 giây là 4,8 lượt/s, cấu hình 200 lượt/s, smoke không tạo đủ backlog | AC10 PASS / SQL PASS |
| laptop | 99 VU đỉnh, 100 VU cấu hình / 387,83 RPS | Join 6,16 / 8.000,71 / 8.001,63. Status 4,37 / 8.000,99 / 8.002,43 | Join 1.638/4.950 (33,09%). Status 112.532/138.930 (81,00%). 635 phản hồi 5xx. `dropped_iterations` 0, lỡ 192.270 mốc poll. | 3.183 lượt theo backend, k6 quan sát 3.125. Đỉnh khoảng 88,87 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. | AC10 FAIL cả độ trễ và tỉ lệ lỗi / `load:verify` PASS, AC7–AC9 đều 0 vi phạm |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ full |

## Booking

| Profile | VU tối đa / RPS | p50 / p95 / p99 hold, order, payment và phát hành | Lỗi theo bước | AC11 / load:verify (AC7–AC9) |
| --- | --- | --- | --- | --- |
| smoke | 4 / 21,76 | Hold 17,81 / 24,76 / 76,83. Order 16,96 / 34,34 / 57,48. Payment 8,87 / 14,54 / 80,22. Tới khi có vé 3.025 / 3.036 / 3.101 | 0/302 request k6 lỗi. 38/38 giao dịch quan sát được vé, 12/50 hold bỏ ngang | AC11 PASS / SQL PASS |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full |

## Webhook storm

| Profile | VU tối đa / RPS | p50 / p95 / p99 webhook | Lỗi / webhook sai chữ ký bị từ chối | AC9 / load:verify |
| --- | --- | --- | --- | --- |
| smoke | 10 / 509,24 theo summary k6 | Webhook 21,24 / 27,35 / 27,63 | 40/40 webhook hợp lệ được nhận, 4/4 chữ ký sai bị từ chối | AC9 PASS / SQL PASS |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full |

## Chaos Redis

| Profile | VU tối đa / RPS | p50 / p95 / p99 theo bước | Lỗi giữ chỗ / fail-open / trạng thái hàng đợi | Đối soát trong 120 giây | AC12 / load:verify |
| --- | --- | --- | --- | --- | --- |
| smoke trước sửa | 10 / 5,92 | Join 16,29 / 6.152,20 / 6.160,31. Status 11,04 / 6.144,16 / 6.149,74. Hold booking 18,46 / 33,12 / 51,44. Order 18,00 / 20,48 / 21,55. Payment 9,37 / 17,96 / 20,25. Tới khi có vé 5.076 / 5.095 / 5.097 | 32/199 request k6 lỗi. Probe hold trả HTTP 500 sau 7.655 ms và thiếu Problem có mô tả. Fail-open tăng 51 → 139. Queue status 200 → 500 → 200, vẫn admitted sau restart | PASS, 1 giây | AC12 và SQL PASS. Kiểm tra Problem FAIL |
| smoke sau sửa | 9 / 5,76 | Join 18,59 / 1.387,70 / 1.393,06. Status 604,91 / 1.376,78 / 1.380,54. Hold booking 20,10 / 46,97 / 68,84. Order 18,07 / 45,87 / 60,81. Payment 9,65 / 74,55 / 112,59. Tới khi có vé 3.519 / 3.554 / 3.568. Probe hold 1.808,35 / 1.812,36 / 1.812,72 | 61/194 request k6 nhận lỗi HTTP. Cả 3 probe hold trả 503 Problem `service_unavailable`, có `Retry-After: 5`. Fail-open tăng 0 → 138. Queue status 200 → 503 → 200, vẫn admitted sau restart | PASS, 1 giây | AC12, Problem và SQL PASS |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ laptop |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ full |

| Kịch bản | VU tối đa / RPS | p50 / p95 / p99 probe hold (ms) | Giữ chỗ và hàng đợi sau khi xoá | Đối soát / load:verify |
| --- | --- | --- | --- | --- |
| Chaos Redis (flush) · trước bản sửa phòng chờ | 7 / 5,62 | 46,98 / 48,14 / 48,24 | 3/3 hold trả 201 khoảng 1,4 giây sau mốc xoá. Một hold dùng token đã cấp ở suất có hàng đợi và hai hold ở suất không hàng đợi. Hai `queueId` trước đó ở trạng thái waiting và admitted đều poll ra 404 `queue_not_found`. Không ghi nhận 5xx. | Bốn khóa tồn kho khớp PostgreSQL sau 10 giây. AC7–AC9 và `task load:verify` PASS, user dev 93 → 93. |
| Chaos Redis (flush) · sau bản sửa phòng chờ | 8 / 3,98 | 19,56 / 20,30 / 20,37 | 3/3 hold trả 201, gồm một hold dùng token đã cấp trước flush. Hai ID cũ trả 404 `queue_not_found`. Join cấp ID mới ở mẫu đầu tiên thành công sau **24,041 giây**. Không ghi nhận 5xx. | Bốn khóa tồn kho khớp PostgreSQL sau 20 giây. AC7–AC9 và `task load:verify` PASS, user dev 93 → 93. |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full |

Chạy bằng `task load:chaos MODE=flush PROFILE=smoke` trên fixture sạch. Lần đo này đặt `TICKETBOX_QUEUE_ADMIT_RATE=1` khi khởi động backend để có cả người đang chờ và người đã được cấp lượt. Redis tiếp tục chạy. Kịch bản chỉ chạy `FLUSHDB SYNC` trên DB 1 ở giây thứ 6. Probe giữ chỗ có thể tự nạp khóa liên quan từ PostgreSQL. Mốc 10 giây là mẫu đầu tiên mà bộ kiểm tra đọc thấy toàn bộ khóa khớp với PostgreSQL, gồm cả hạng vé ngoài probe. Kịch bản lấy mẫu mỗi 2 giây.

Trước bản sửa, FLUSHDB xóa cả cấu hình phòng chờ và yêu cầu vào hàng mới có thể nhận `409 queue_not_open` cho đến khi catalog đồng bộ lại. Sau bản sửa, Queue phục hồi cấu hình từ PostgreSQL mỗi 30 giây. Smoke thử join lại theo nhịp 7 giây nên 24,041 giây là thời điểm quan sát được ID mới, gồm độ trễ lấy mẫu. Người đang chờ nhận ID mới sau khi xác minh lại Turnstile, rồi web hiện “Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng”. Vitest xác nhận hành vi này. Người đã có token còn hạn vẫn dùng token đó để giữ chỗ.

## Grafana và giới hạn phép đo

Dùng dashboard M4.3 với suất `019b76da-a800-7000-8100-00000000000a` và khung giờ của summary. Đối chiếu tỷ lệ cấp lượt từ `rate(ticketbox_queue_admitted_total{job="ticketbox-loadtest"}[15s])` với cấu hình ở đoạn có backlog. Đối chiếu Hikari active/pending, CPU backend và Docker, Redis reconnect/fail-open, độ trễ API và các percentile k6 qua Prometheus remote write. Bộ số liệu Prometheus mà Grafana dùng ghi nhận Hikari cao nhất 1/20 kết nối active, pending bằng 0 và CPU tiến trình backend cao nhất khoảng 21,1% trong các cửa sổ smoke. Không có dấu hiệu cạn Hikari ở độ phân giải scrape 5 giây. Trước bản sửa, p95 join và status tăng lên khoảng 6,15 giây khi Redis dừng và probe hold nhận 500 sau 7,66 giây. Ở lần chạy lại, p95 join và status xấp xỉ 1,38 giây, còn p95 ba probe hold là 1,81 giây. Redis dùng AOF, entry được probe giữ trạng thái admitted sau khi Redis lên lại.

Khi đọc RPS của storm, dùng số request tuyệt đối và thời lượng cạnh nhau vì đợt gửi webhook smoke chỉ kéo dài một phần giây. k6, backend, VM Docker và observability chia tài nguyên cùng máy. Khi có baseline laptop hoặc full, ghi điểm bão hòa từ thời điểm bắt đầu lỡ mốc poll hoặc tăng hàng chờ Hikari.

Ở spike laptop, mẫu CPU hệ thống chạm 100% lúc 11:51:35. CPU tiến trình backend đạt đỉnh 68,93% và bộ đếm Redis rate-limit fail-open đã tăng 7.355 ở mẫu 11:52:05, rồi tăng lên 59.635 ở cuối cửa sổ. Hikari active đạt tối đa 1/20, pending luôn bằng 0 ở độ phân giải 5 giây. Log k6 ghi timeout join và poll. Các quan sát chưa xác định thành phần gây bão hòa trên máy dùng chung. Snapshot hiện hành thiếu chuỗi độ dài hàng đợi, độ trễ API phía server và mã HTTP từng phản hồi. Độ trễ trong bảng lấy từ summary k6. Chưa có phép đo full để so sánh.

Bằng chứng spike laptop nằm trong `test-results/load/` với tiền tố `spike-laptop-20261211T045100Z`, gồm summary JSON, kiểm tra SQL, kết quả verify sau lượt đo và snapshot Prometheus.

### Việc nên làm tiếp

Khi Redis dừng, p95 của probe `POST /holds` là 1,81 giây. Độ trễ tích lũy qua các thao tác Redis nối tiếp trong luồng giữ chỗ, gồm rate limit, kiểm tra idempotency và Lua. Mỗi lệnh Redis có thể chờ tới timeout 400 ms. Đề xuất circuit breaker cho Redis. Sau N lỗi liên tiếp, mở breaker trong vài giây để `POST /holds` và các thao tác bắt buộc cần Redis trả ngay `503 service_unavailable`. Rate limit tiếp tục fail-open theo ADR-009.

Đánh giá fallback giữ chỗ chỉ dùng PostgreSQL trong một phép đo riêng. Cách này có thể duy trì bán vé khi Redis gián đoạn, nhưng mọi request tranh vé sẽ đi vào PostgreSQL, tăng tranh chấp trên các dòng tồn kho và có thể làm cạn pool JDBC. Phép đo cần kiểm tra guard chống oversell, idempotency, giới hạn tải khi vào fallback và đối soát khi Redis phục hồi. Chính sách hiện tại từ chối giữ chỗ khi Redis gián đoạn.

Phân loại 635 phản hồi 5xx của spike laptop theo mã HTTP, route và nội dung Problem trước khi tiếp tục các lượt đo. [PM-009](../postmortems/PM-009-spike-laptop-5xx.md)

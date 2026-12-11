# Baseline tải M4.4–M4.5

Dùng cùng cấu hình và cách tính dưới đây khi so sánh với Phase 6. Smoke xác nhận đường đi và bất biến trên bộ tải nhỏ.

## Trạng thái

**2026-12-12.** M4.4 đã đóng theo phạm vi đạt được. Baseline đầy đủ tạm dừng và chuyển sang M4.5. M4.5 bắt buộc hoàn tất trước Phase 6.

- **SHA đo cuối** `816b5d60c803542036fbd8b2eba6a6a7c0591ad8`. Đã có số liệu smoke cho spike, booking, webhook, chaos restart và chaos flush. Hai lượt spike laptop nhiều IP và một IP đã đo trên SHA này, PASS AC10 và `load:verify`.
- **SHA công cụ tại thời điểm đóng** `ba7d17b228529275e93e538c28089fec159a420d`. Diff từ SHA đo cuối gồm `Taskfile.yml`, `infra/k6/load.sh`, `infra/k6/redis-diagnostics.sh` và tài liệu baseline.
- **Còn thiếu** laptop booking, webhook, chaos restart, chaos flush. Full còn cả sáu lượt, gồm spike nhiều IP và một IP, booking, webhook, chaos restart, chaos flush.
- **PM-010 · Chấp nhận (theo dõi).** Hai lượt spike laptop cuối không tái hiện 503. Giữ điều kiện mở lại khi tiếp tục M4.5. [PM-010](../postmortems/PM-010-spike-single-ip-redis-timeout.md)

## Tóm tắt

Hai lượt spike laptop trên SHA `816b5d60c803542036fbd8b2eba6a6a7c0591ad8` PASS AC10. P95 join nhiều IP và một IP lần lượt 10,45 ms và 7,38 ms. Lỗi join, HTTP 500 và HTTP 503 đều 0.
Cả hai lượt PASS `task load:verify`. AC7 có 0 dòng oversell, kiểm tra paid và vé trùng đều 0 vi phạm. DB dev có 93 user trước và sau khi đo.
Các lượt còn lại chuyển sang M4.5. AC7, AC10, AC11, AC12 và các bất biến ở full chưa có kết luận.

## Máy và cấu hình

Baseline hiện tại bắt đầu với working tree sạch tại SHA `816b5d60c803542036fbd8b2eba6a6a7c0591ad8`. Máy MacBook Pro dùng Apple M4 Pro (8 lõi hiệu năng và 4 lõi tiết kiệm điện), RAM 24 GB, macOS 26.5.2. Docker Desktop 4.36.0 được cấu hình 10 GiB RAM. Trước lượt đo đầu tiên, `ticketbox.app.users` có 93 dòng.

Các mốc smoke, đối chứng PM-009 và spike dẫn đến PM-010 ở SHA `f230df0344db18df851063df91c70d7097a4632e` là lịch sử.

| Thông số | Giá trị |
| --- | --- |
| CPU, RAM máy smoke | Apple M4 Pro, 12 lõi (8P + 4E), RAM 24 GB |
| Docker Desktop, CPU/RAM cấp cho VM | Docker Desktop 4.36.0, 12 vCPU, RAM cấu hình 10 GiB (Docker Engine báo 9,70 GiB) |
| Git SHA lịch sử lúc chạy smoke | `ea366e5816a7a95eea0aeefddd20c28df312f6b1`, working tree có thay đổi M4.4 |
| Git SHA lịch sử lúc chạy laptop | `31b2ba42d93d1226020c748d2c476f5c3bdc09a9`. Trước đo, working tree chỉ có tài liệu baseline chưa được theo dõi. |
| Thời gian đo lịch sử laptop | Spike ngày 2026-12-11, 11:51:04–11:57:14 (UTC+7), k6 chạy 370,99 giây. |
| Docker Desktop lúc đo lịch sử laptop | 4.36.0. VM có 12 vCPU, RAM cấu hình 10 GiB. Docker Engine báo 10.419.486.720 byte, tương đương 9,70 GiB. |
| Git SHA nền lúc đo lịch sử sau ADR-011 | `1521f37fcac65db50d5589a3a47e682c2dd098dd`, working tree có thay đổi limiter Lua, k6 và tài liệu M4.4. |
| Cửa sổ lịch sử Prometheus spike laptop nhiều IP | 2026-12-11, 22:09:31–22:15:35 (UTC+7), k6 chạy 357,61 giây |
| Cửa sổ lịch sử Prometheus spike laptop một IP | 2026-12-11, 22:17:28–22:23:31 (UTC+7), k6 chạy 357,01 giây |
| Cửa sổ Prometheus spike laptop nhiều IP | 2026-12-11, 23:29:34–23:35:42 (UTC+7), k6 chạy 357,01 giây |
| Cửa sổ Prometheus spike laptop một IP | 2026-12-11, 23:37:35–23:43:42 (UTC+7), k6 chạy 357,00 giây |
| User dev `ticketbox.app.users`, trước → sau trên SHA `816b5d6` | 93 → 93 qua cả hai lượt |
| Docker Engine trong baseline hiện tại | 12 vCPU, 10.419.486.720 byte (~9,70 GiB) |
| SHA và thời gian đo full | Chưa chạy |
| Số user `ticketbox.app.users` ở lượt lịch sử | 93 trước khi chuẩn bị và 93 sau spike laptop. |
| DB và Redis | `ticketbox_load`, Redis DB 1 |
| Hikari pool / JobRunr worker | 20 / 4 mặc định |
| Redis command / connect timeout sau bản sửa | 400 ms / 1 giây |
| Cấp lượt / hold TTL / đối soát | 200 lượt/giây / 60 giây / 30 giây |
| Lấy mẫu OTel | 10% trace gốc, lấy mẫu theo parent cho span con |
| Token | 20.000 buyer, hết hạn sau 2 giờ, audience riêng `vehub-loadtest` |

## Cách chạy và ghi nhận

Redis diagnostics bật mặc định trong `task load` và `task load:chaos`. Mỗi lượt lưu và đối chiếu đủ ba thiết lập Redis trước và sau. Chaos restart lưu epoch stop/start và lúc bật lại diagnostics. Chaos flush lưu mốc FLUSHDB và thời điểm quan sát thấy tồn kho khớp để đối chiếu với mốc mở lại phòng chờ từ k6.

| Profile | Buyer dùng trong queue | Vé suất (a) | Vé suất (b) | Join / poll |
| --- | ---: | ---: | ---: | --- |
| smoke | 50 | 5.000 | 500 | 10 giây / 12 giây |
| laptop | 5.000 | 1.250 | 500 | 60 giây / 300 giây |
| full | 20.000 | 5.000 | 500 | 60 giây / 300 giây |

Executor `ramping-arrival-rate` khởi chạy 400 nhóm trong 60 giây ở full. Mỗi nhóm gồm 50 buyer. VU giãn các lượt join trong nhóm, tương đương khoảng 333 request join/giây trước khi bão hòa. Từng buyer có JWT và lịch poll riêng, cách 3 giây giữa các mốc. Spike tiếp tục poll sau khi được cấp lượt. Booking thay poll bằng giữ chỗ và thanh toán khi buyer được cấp lượt. k6 tái sử dụng kết nối và cùng tài nguyên máy với backend, do đó mô phỏng lưu lượng request theo người dùng, không đo chi phí duy trì 20.000 kết nối riêng. Khi máy bão hòa, ghi VU tối đa, request/giây, `dropped_iterations` và số mốc poll bị lỡ. Giữ cấu hình profile ở mức đã công bố.

Webhook storm tạo 500 đơn ở full, 120 ở laptop và 10 ở smoke. Kịch bản gửi 3–5 bản giống nhau đồng thời cho mỗi đơn, thêm số webhook sai chữ ký bằng 10% số lượt gửi hợp lệ. Chaos dùng luồng booking, dừng Redis ở giây 60 và bật lại sau 30 giây. Smoke dùng mốc 6 và 8 giây để kiểm tra đường đi. Redis Compose lưu AOF nên cần ghi nhận kết quả poll sau restart để xác định trạng thái hàng đợi còn hay mất.

Các summary JSON, kết quả SQL và snapshot Prometheus nằm trong `test-results/load/`. Smoke ban đầu chạy ngày 2026-12-10 từ 23:49 đến 23:55 (UTC+7). Chaos được đo lại ngày 2026-12-11 lúc 00:18 (UTC+7). Các số thời gian trong bảng dùng ms. VU là đỉnh mẫu k6 nếu có, riêng storm ghi số VU đã chạy vì đợt tải kết thúc trước mẫu gauge định kỳ. `med` là p50. Khoảng từ thanh toán tới có vé tính từ lúc gửi request thanh toán đến lần poll đầu thấy đủ vé, gồm độ phân giải poll 3 giây. Tỷ lệ lỗi theo bước ghi cả lỗi nghiệp vụ như hết vé. Chỉ ngưỡng join và hold lấy từ SPEC. Spike còn có yêu cầu không 5xx. Kiểm tra bất biến tách khỏi các phép đo độ trễ.

## Cách tiếp tục (M4.5)

### Chuẩn bị

- Đọc `AGENTS.md`, xác nhận SHA bằng `git rev-parse HEAD` và working tree sạch bằng `git status --short`. Dừng nếu có thay đổi code hoặc cấu hình chưa commit. Ghi SHA, thời gian và tài nguyên Docker Desktop thực tế. Mốc tham chiếu đang có là 12 vCPU và 10 GiB RAM cấu hình (Docker Engine báo khoảng 9,70 GiB).
- Dừng `task dev` vì Redis dùng chung với loadtest. Kiểm tra hạ tầng bằng `task infra:ps`, xin chạy `task infra:up` nếu hạ tầng chưa chạy, sau đó xin chạy `task obs:up`. Ghi số user `ticketbox.app.users` trước phép đo đầu bằng số baseline do `task load:reset` lưu.
- Đo bốn lượt laptop còn thiếu trước, rồi đo cả sáu lượt full. Dùng nhiều IP mặc định, trừ lượt spike full có `SINGLE_IP=true`. Xin duyệt từng lệnh nhóm B2 theo `AGENTS.md`.

### Mỗi lượt dùng một fixture

1. Dừng phiên `task load:up` trước đó.
2. Chạy `task load:reset`, sau đó `task load:prepare PROFILE=<profile>`.
3. Chạy `task load:up` ở terminal riêng. Đợi backend và mock-payment sẵn sàng.
4. Chạy đúng lệnh ở hàng tương ứng. Mỗi hàng lệnh là một lượt độc lập.
5. Chạy `task load:verify`, lưu output riêng và đối chiếu trạng thái Redis trước/sau của lượt đó.

| Profile | Lệnh cho từng lượt còn thiếu |
| --- | --- |
| Laptop | `task load SCENARIO=booking PROFILE=laptop` |
| Laptop | `task load SCENARIO=webhook PROFILE=laptop` |
| Laptop | `task load:chaos PROFILE=laptop` |
| Laptop | `task load:chaos MODE=flush PROFILE=laptop` |
| Full | `task load SCENARIO=spike PROFILE=full` |
| Full, một IP | `task load SCENARIO=spike PROFILE=full SINGLE_IP=true` |
| Full | `task load SCENARIO=booking PROFILE=full` |
| Full | `task load SCENARIO=webhook PROFILE=full` |
| Full | `task load:chaos PROFILE=full` |
| Full | `task load:chaos MODE=flush PROFILE=full` |

### Quy tắc dừng và phân loại

- Dừng toàn bộ nếu có HTTP 500, HTTP 503 thiếu Problem có mô tả, hoặc `load:verify` FAIL. Giữ hiện vật và mở postmortem trạng thái **Đang sửa** cho lỗi mới. Mở lại PM-010 khi đạt điều kiện bên dưới.
- Ngoài cửa sổ chaos, đối chiếu `503 service_unavailable` và thời điểm timeout với SLOWLOG/LATENCY, độ trễ Lettuce, CPU hệ thống và backend. Redis server dưới 100 ms cùng CPU máy bão hòa thì ghi số lượng vào cột **503 (môi trường)** và tiếp tục. Redis server từ 100 ms hoặc CPU chưa bão hòa thì dừng và mở lại PM-010. Nếu thiếu dữ liệu cùng khung giờ, giữ hiện vật và làm rõ trước khi phân loại.
- Cửa sổ chaos restart tính từ lúc stop Redis đến 15 giây sau khi Redis start lại. Cửa sổ chaos flush tính từ FLUSHDB đến khi tồn kho khớp và cấu hình phòng chờ đã phục hồi, tối đa 30 giây. Chỉ ghi `503 service_unavailable` có Problem mô tả ở endpoint phụ thuộc Redis trong hai cửa sổ vào cột **503 (chaos dự kiến)**. Ghi `404 queue_not_found` sau flush là dự kiến. Ngoài cửa sổ áp dụng quy tắc PM-010.
- Ngưỡng SPEC FAIL được ghi vào bảng. Khi máy bão hòa hoặc container bị kill khiến lượt đo dở dang, ghi **không hoàn thành**, lưu bằng chứng và chuẩn bị lại fixture cho kịch bản kế tiếp. Giữ nguyên tải, kịch bản và ngưỡng. Luôn ưu tiên điều kiện dừng toàn bộ.

### Hiện vật và kết luận

- Lưu summary k6, kết quả `load:verify`, snapshot Prometheus theo cửa sổ, timestamp chaos và mẫu lỗi đã lọc trong `test-results/load/` với tiền tố run ID. Giữ thư mục `<run>-redis/` chứa SLOWLOG/LATENCY, INFO, CPU Docker và cấu hình Redis trước/sau. Đối chiếu đủ ba tham số đã khôi phục, kể cả khi lượt lỗi hoặc bị ngắt. Sao chép snapshot dùng tên chung sang tên theo run ID trước lượt tiếp theo.
- Điền các hàng chưa đo. Ghi p50/p95/p99 theo bước, RPS/VU đỉnh, tỉ lệ lỗi, status/code, timeout, dropped iterations, EVAL/request, tốc độ cấp lượt và kết quả bất biến. Đối chiếu Hikari, CPU, lệnh Redis/s, fail-open, hàng đợi và p95 theo URI để kết luận điểm bão hòa, so sánh laptop/full và ghi ảnh hưởng của k6 chạy cùng máy.
- Xác nhận số user dev cuối bằng số đầu. Tổng hợp PASS/FAIL ở full cho AC7, AC10, AC11, AC12 và các bất biến thanh toán, vé, chữ ký webhook, phục hồi tồn kho trong 120 giây và mở lại phòng chờ sau flush trong 30 giây. Nếu có FAIL, ghi phân tích và chờ quyết định của người dùng trước khi đóng M4.5.

### Prompt bàn giao

> Tiếp tục M4.5 theo `docs/loadtest/baseline.md`, mục “Cách tiếp tục (M4.5)”. Xác nhận SHA và working tree sạch, dừng `task dev`, xin từng lệnh nhóm B2. Đo bốn lượt laptop còn thiếu rồi sáu lượt full theo bảng, dùng fixture mới và chạy `load:verify` sau mỗi lượt. Áp dụng các cửa sổ chaos và quy tắc dừng PM-010, lưu hiện vật theo run ID. Điền baseline, kết luận điểm bão hòa và các tiêu chí full, xác nhận số user dev trước/sau. Không đổi code, cấu hình, kịch bản k6 hay ngưỡng. Chạy `task lint` và in lệnh commit gợi ý. Không commit.

## Spike

| Profile | VU tối đa / RPS | p50 / p95 / p99 join và status | Lỗi join / status / 5xx | Cấp lượt thực tế / cấu hình | AC10 / load:verify | 503 (môi trường) | 503 (chaos dự kiến) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Lịch sử smoke | 9 / 12,61 | Join 15,60 / 23,80 / 82,67. Status 13,91 / 31,09 / 101,29 | Join 0/50, status 0/200, 5xx 0 | 50 lượt. Đỉnh đo theo cửa sổ scrape 5 giây là 4,8 lượt/s, cấu hình 200 lượt/s, smoke không tạo đủ backlog | AC10 PASS / SQL PASS | — | — |
| Lịch sử laptop trước bản sửa PM-009 | 99 VU đỉnh, 100 VU cấu hình / 387,83 RPS | Join 6,16 / 8.000,71 / 8.001,63. Status 4,37 / 8.000,99 / 8.002,43 | Join 1.638/4.950 (33,09%). Status 112.532/138.930 (81,00%). 635 phản hồi 503. `dropped_iterations` 0, lỡ 192.270 mốc poll. | 3.183 lượt theo backend, k6 quan sát 3.125. Đỉnh khoảng 88,87 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. | AC10 FAIL cả độ trễ và tỉ lệ lỗi / `load:verify` PASS, AC7–AC9 đều 0 vi phạm | — | — |
| Lịch sử laptop nhiều IP (SHA `f230df0`) | 100 / 1.412,17 RPS (505.000 request) | Join 2,17 / 5,67 / 11,32 ms. Status 4,10 / 10,69 / 48,61 ms | Join 0/5.000, status 0/500.000. HTTP 200: 505.000, HTTP 500/503: 0. Không có mẫu Problem. Timeout, dropped iterations và lỡ poll đều 0 | 5.000 lượt, đỉnh 88,94 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. Redis 4.154,45 lệnh/s, EVAL/request 0, EVALSHA/request 2,00248 | AC10 và `load:verify` PASS. AC7: 0 dòng. AC8–AC9: 0 vi phạm | — | — |
| Lịch sử laptop `SINGLE_IP=true` (SHA `f230df0`) | 99 / 1.395,17 RPS (498.083 request) | Join 2,31 / 7,68 / 27,33 ms. Status 4,10 / 50,81 / 1.142,44 ms | Join 0/4.950, status 1.049/493.133 (0,213%). HTTP 200: 497.034, HTTP 503 `service_unavailable`: 1.049 ở status, HTTP 500: 0. Lưu 20 mẫu Problem. Timeout k6 và dropped iterations: 0. Lỡ 1.867 mốc poll | 4.950 lượt, đỉnh 88,87 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. Redis 4.108,13 lệnh/s, EVAL/request 0, EVALSHA/request 2,00200 | AC10 và `load:verify` PASS. AC7: 0 dòng, AC8–AC9: 0 vi phạm. k6 FAIL ngưỡng `unexpected_5xx` | — | — |
| laptop nhiều IP | 99 / 1.400,38 RPS (499.950 request) | Join 2,46 / 10,45 / 68,56 ms. Status 4,09 / 13,67 / 77,05 ms | Join 0/4.950, status 0/495.000. HTTP 200: 499.950, HTTP 500/503: 0. Timeout k6, dropped iterations và lỡ poll đều 0 | 4.950 lượt, đỉnh 88,94 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. Redis 4.068,35 lệnh/s, EVAL/request 0, EVALSHA/request 2,00253 | AC10 và `load:verify` PASS. AC7: 0 dòng. AC8–AC9: 0 vi phạm | 0 | — |
| laptop `SINGLE_IP=true` | 99 / 1.400,40 RPS (499.950 request) | Join 2,39 / 7,38 / 37,33 ms. Status 3,97 / 14,49 / 103,24 ms | Join 0/4.950, status 0/495.000. HTTP 200: 499.950, HTTP 500/503: 0. Timeout k6, dropped iterations và lỡ poll đều 0 | 4.950 lượt, đỉnh 88,86 lượt/s trên cửa sổ 15 giây, cấu hình 200 lượt/s. Redis 4.079,43 lệnh/s, EVAL/request 0, EVALSHA/request 2,00253 | AC10 và `load:verify` PASS. AC7: 0 dòng. AC8–AC9: 0 vi phạm | 0 | — |
| full nhiều IP | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |
| full `SINGLE_IP=true` | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |

### Đối chứng PM-009 sau ADR-011

Phần này lưu lịch sử các lượt trước và sau bản sửa PM-009.

Spike laptop FAIL AC10. P95 join 8.000,71 ms, lỗi join 33,09% và lỡ 192.270 mốc poll.
`task load:verify` PASS, gồm AC7 với 0 dòng oversell. Database dev có 93 user trước và sau lượt đo.
Đối chiếu Prometheus xác định cả 635 phản hồi 5xx trước bản sửa đều là 503 ở bước poll. Các lượt chẩn đoán xác nhận code `service_unavailable`. [PM-009](../postmortems/PM-009-spike-laptop-5xx.md)
Sau ADR-011, cả hai lượt spike laptop PASS AC10. P95 join nhiều IP và một IP lần lượt 7,18 ms và 6,23 ms. Cả hai có 0 lỗi join, 0 phản hồi 503 và 0 timeout.

Hai lần chạy dùng profile laptop và fixture mới cho từng lần. Mặc định k6 gộp 10 buyer vào một IP giả lập. `SINGLE_IP=true` đưa toàn bộ buyer vào một IP. Các hạn mức riêng của profile loadtest giữ nguyên giữa hai lần. Giá trị `EVAL` và `EVALSHA` tính từ các lệnh hoàn thành mà Lettuce quan sát trên toàn backend, gồm cả lệnh ngoài rate limiter. Các lệnh gọi bên trong Lua nằm ngoài số liệu này.

| Lượt đo, giờ UTC+7 ngày 2026-12-11 | Request / RPS | Join p50/p95/p99 (ms), lỗi | Status p50/p95/p99 (ms) | 503 / timeout k6 / lỡ poll / dropped | Redis lệnh/s · EVAL/request · EVALSHA/request | CPU backend đỉnh · CPU máy đỉnh | AC10 / verify |
| --- | ---: | --- | --- | --- | --- | --- | --- |
| Gốc, một IP, 11:51:04–11:57:14 | 143.880 / 387,83 | 6,16 / 8.000,71 / 8.001,63 · 33,09% | 4,37 / 8.000,99 / 8.002,43 | 635 / 93.819 / 192.270 / 0 | Chưa thu Lettuce | 68,93% · 100% | FAIL / PASS |
| Chẩn đoán trước sửa, một IP, 12:05:09–12:11:08 | 134.164 / 374,76 | 4,17 / 8.000,60 / 8.001,52 · 35,27% | 0 / 8.000,17 / 8.001,49 | 10 / 90.431 / 191.186 / 0 | Khoảng 59.000 · 79,28 · 0,23 | 72,45% · 100% | FAIL / PASS |
| Sau sửa, nhiều IP, 12:39:12–12:45:15 | 499.950 / 1.400,41 | 2,17 / 7,18 / 24,61 · 0% | 4,79 / 21,28 / 79,87 | 0 / 0 / 0 / 0 | 4.124,24 · 0,000006 · 2,002 | 93,92% · 100% | PASS / PASS |
| Sau sửa, một IP, 12:46:47–12:52:50 | 499.950 / 1.400,41 | 2,33 / 6,23 / 29,95 · 0% | 3,95 / 8,25 / 24,81 | 0 / 0 / 0 / 0 | 4.124,23 · 0 · 2,002 | 85,36% · 100% | PASS / PASS |

Thời điểm kết thúc bao gồm 5 giây để Prometheus scrape counter cuối. Số bucket IP poll giả lập còn TTL cuối lượt là 449 với nhiều IP và 1 với một IP. Cả hai đạt đỉnh 99 VU, quan sát đủ 4.950 lượt admit, đạt đỉnh khoảng 88,87 lượt/s trong cửa sổ 15 giây so với cấu hình 200 lượt/s và ghi 0 lỗi status. Hikari pending, Hikari timeout và Redis rate-limit fail-open đều bằng 0. User dev trước và sau mỗi lượt là 93. Hai bộ hiện vật trong `test-results/load/` có tiền tố `spike-laptop-20261211T053909Z` và `spike-single-ip-laptop-20261211T054645Z`.

## Booking

Các hàng chưa đo thuộc M4.5.

| Profile | VU tối đa / RPS | p50 / p95 / p99 hold, order, payment và phát hành | Lỗi theo bước | AC11 / load:verify (AC7–AC9) | 503 (môi trường) | 503 (chaos dự kiến) |
| --- | --- | --- | --- | --- | --- | --- |
| Lịch sử smoke | 4 / 21,76 | Hold 17,81 / 24,76 / 76,83. Order 16,96 / 34,34 / 57,48. Payment 8,87 / 14,54 / 80,22. Tới khi có vé 3.025 / 3.036 / 3.101 | 0/302 request k6 lỗi. 38/38 giao dịch quan sát được vé, 12/50 hold bỏ ngang | AC11 PASS / SQL PASS | — | — |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop | — | — |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |

## Webhook storm

| Profile | VU tối đa / RPS | p50 / p95 / p99 webhook | Lỗi / webhook sai chữ ký bị từ chối | AC9 / load:verify | 503 (môi trường) | 503 (chaos dự kiến) |
| --- | --- | --- | --- | --- | --- | --- |
| Lịch sử smoke | 10 / 509,24 theo summary k6 | Webhook 21,24 / 27,35 / 27,63 | 40/40 webhook hợp lệ được nhận, 4/4 chữ ký sai bị từ chối | AC9 PASS / SQL PASS | — | — |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop | — | — |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |

## Chaos Redis

| Profile | VU tối đa / RPS | p50 / p95 / p99 theo bước | Lỗi giữ chỗ / fail-open / trạng thái hàng đợi | Đối soát trong 120 giây | AC12 / load:verify | 503 (môi trường) | 503 (chaos dự kiến) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Lịch sử smoke trước sửa | 10 / 5,92 | Join 16,29 / 6.152,20 / 6.160,31. Status 11,04 / 6.144,16 / 6.149,74. Hold booking 18,46 / 33,12 / 51,44. Order 18,00 / 20,48 / 21,55. Payment 9,37 / 17,96 / 20,25. Tới khi có vé 5.076 / 5.095 / 5.097 | 32/199 request k6 lỗi. Probe hold trả HTTP 500 sau 7.655 ms và thiếu Problem có mô tả. Fail-open tăng 51 → 139. Queue status 200 → 500 → 200, vẫn admitted sau restart | PASS, 1 giây | AC12 và SQL PASS. Kiểm tra Problem FAIL | — | — |
| Lịch sử smoke sau sửa | 9 / 5,76 | Join 18,59 / 1.387,70 / 1.393,06. Status 604,91 / 1.376,78 / 1.380,54. Hold booking 20,10 / 46,97 / 68,84. Order 18,07 / 45,87 / 60,81. Payment 9,65 / 74,55 / 112,59. Tới khi có vé 3.519 / 3.554 / 3.568. Probe hold 1.808,35 / 1.812,36 / 1.812,72 | 61/194 request k6 nhận lỗi HTTP. Cả 3 probe hold trả 503 Problem `service_unavailable`, có `Retry-After: 5`. Fail-open tăng 0 → 138. Queue status 200 → 503 → 200, vẫn admitted sau restart | PASS, 1 giây | AC12, Problem và SQL PASS | — | — |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ laptop | — | — |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |

| Kịch bản | VU tối đa / RPS | p50 / p95 / p99 probe hold (ms) | Giữ chỗ và hàng đợi sau khi xoá | Đối soát / load:verify | 503 (môi trường) | 503 (chaos dự kiến) |
| --- | --- | --- | --- | --- | --- | --- |
| Chaos Redis (flush) · trước bản sửa phòng chờ | 7 / 5,62 | 46,98 / 48,14 / 48,24 | 3/3 hold trả 201 khoảng 1,4 giây sau mốc xoá. Một hold dùng token đã cấp ở suất có hàng đợi và hai hold ở suất không hàng đợi. Hai `queueId` trước đó ở trạng thái waiting và admitted đều poll ra 404 `queue_not_found`. Không ghi nhận 5xx. | Bốn khóa tồn kho khớp PostgreSQL sau 10 giây. AC7–AC9 và `task load:verify` PASS, user dev 93 → 93. | — | — |
| Chaos Redis (flush) · sau bản sửa phòng chờ | 8 / 3,98 | 19,56 / 20,30 / 20,37 | 3/3 hold trả 201, gồm một hold dùng token đã cấp trước flush. Hai ID cũ trả 404 `queue_not_found`. Join cấp ID mới ở mẫu đầu tiên thành công sau **24,041 giây**. Không ghi nhận 5xx. | Bốn khóa tồn kho khớp PostgreSQL sau 20 giây. AC7–AC9 và `task load:verify` PASS, user dev 93 → 93. | — | — |
| laptop | Chờ đo | Chờ đo | Chờ đo | Chờ laptop | — | — |
| full | Chờ đo | Chờ đo | Chờ đo | Chờ full | — | — |

Chạy bằng `task load:chaos MODE=flush PROFILE=smoke` trên fixture sạch. Lần đo này đặt `TICKETBOX_QUEUE_ADMIT_RATE=1` khi khởi động backend để có cả người đang chờ và người đã được cấp lượt. Redis tiếp tục chạy. Kịch bản chỉ chạy `FLUSHDB SYNC` trên DB 1 ở giây thứ 6. Probe giữ chỗ có thể tự nạp khóa liên quan từ PostgreSQL. Mốc 10 giây là mẫu đầu tiên mà bộ kiểm tra đọc thấy toàn bộ khóa khớp với PostgreSQL, gồm cả hạng vé ngoài probe. Kịch bản lấy mẫu mỗi 2 giây.

Trước bản sửa, FLUSHDB xóa cả cấu hình phòng chờ và yêu cầu vào hàng mới có thể nhận `409 queue_not_open` cho đến khi catalog đồng bộ lại. Sau bản sửa, Queue phục hồi cấu hình từ PostgreSQL mỗi 30 giây. Smoke thử join lại theo nhịp 7 giây nên 24,041 giây là thời điểm quan sát được ID mới, gồm độ trễ lấy mẫu. Người đang chờ nhận ID mới sau khi xác minh lại Turnstile, rồi web hiện “Phòng chờ vừa khởi động lại, bạn đã được xếp lại hàng”. Vitest xác nhận hành vi này. Người đã có token còn hạn vẫn dùng token đó để giữ chỗ.

## Grafana và giới hạn phép đo

### Hai lượt spike laptop trên SHA `816b5d6`

Spike laptop nhiều IP đạt đỉnh 16 người chờ. Hikari active tối đa 1, pending và timeout bằng 0. CPU backend đỉnh 83,07%, CPU hệ thống chạm 100% ở 21/74 mẫu và CPU Redis theo Docker đỉnh 25,00%. P95 phía server trên cửa sổ 30 giây đạt đỉnh 68,97 ms ở join và 44,70 ms ở poll. Fail-open bằng 0. Lettuce đo tối đa 106,76 ms cho EVALSHA và 94,14 ms cho GET. SLOWLOG có một lệnh thu thập 13,00 ms, không có sự kiện LATENCY. Ba thiết lập Redis sau lượt khớp bản gốc. Hiện vật ở `test-results/load/spike-laptop-20261211T162932Z-redis/`.

Spike laptop một IP đạt đỉnh 101 người chờ. Hikari active tối đa 2, pending và timeout bằng 0. CPU backend đỉnh 71,24%, CPU hệ thống chạm 100% ở 23/74 mẫu, CPU Redis theo Docker đỉnh 27,30%. P95 phía server trên cửa sổ 30 giây đạt đỉnh 38,59 ms ở join và 52,66 ms ở poll. Fail-open bằng 0. Lettuce đo tối đa 92,86 ms cho EVALSHA và 93,02 ms cho GET. SLOWLOG ghi lệnh lâu nhất 23,86 ms, không có sự kiện LATENCY. Ba thiết lập Redis sau lượt khớp bản gốc. Hiện vật ở `test-results/load/spike-single-ip-laptop-20261211T163733Z-redis/`.

Hai lượt dùng k6 cùng máy với backend và Docker Desktop. Cả hai đều có mẫu CPU hệ thống ở 100% nhưng không có timeout hoặc lỡ poll. Chưa có số liệu full để so sánh.

### Lịch sử spike trước khi bổ sung quan sát PM-010

Hai lượt spike laptop PASS AC10 trên SHA lịch sử. P95 join là 5,67 ms với nhiều IP và 7,68 ms với một IP. Lỗi join đều 0%.
Một IP ghi 1.049 HTTP 503 `service_unavailable` ở poll, đồng thời backend ghi timeout lệnh Redis. Không có HTTP 500 hay timeout k6. Dừng baseline để điều tra. [PM-010](../postmortems/PM-010-spike-single-ip-redis-timeout.md)
Cả hai lượt PASS `task load:verify`. AC7 có 0 dòng, kiểm tra paid và vé trùng đều 0 vi phạm. DB dev có 93 user trước và sau khi đo.
Full chưa chạy. AC7, AC10, AC11, AC12 và các bất biến ở full chưa có kết luận.

Spike laptop nhiều IP đạt đỉnh 102 người chờ. Hikari active, pending và timeout bằng 0 ở độ phân giải scrape 5 giây. Counter fail-open bằng 0. P95 phía server đạt đỉnh 5,82 ms ở route join và 44,77 ms ở route poll, tính trên cửa sổ 30 giây. `system_cpu_usage` chạm 100% ở 24/74 mẫu, lần đầu lúc 22:10:06 (UTC+7), không có mốc poll bị lỡ. Metric CPU tiến trình backend đạt đỉnh 1,0475 theo giá trị JVM báo cáo. k6 chạy cùng máy nên số liệu CPU hệ thống phản ánh tải dùng chung.

Spike laptop một IP đạt đỉnh 99 người chờ. Hikari active, pending và timeout đều bằng 0. P95 phía server đạt đỉnh 8,26 ms ở join và 991,15 ms ở poll, tính trên cửa sổ 30 giây. CPU backend đạt đỉnh 80,10%. CPU hệ thống đạt 100% ở 27/73 mẫu, gồm hai mẫu sát đợt 503 lúc 22:20:18–22:20:20 (UTC+7). Trong cụm này, backend ghi Redis timeout ở job cấp lượt và counter fail-open tăng từ 0 lên 75. Counter server và k6 khớp nhau ở 1.049 phản hồi 503. Đợt lỗi xảy ra trên đường Redis phía backend, còn nguyên nhân gốc của timeout chưa được xác định. CPU dùng chung có thể góp phần. Full chưa chạy nên chưa có số liệu để so sánh laptop/full. [PM-010](../postmortems/PM-010-spike-single-ip-redis-timeout.md)

Hiện vật hai lượt trong `test-results/load/` có tiền tố `spike-laptop-20261211T150929Z` và `spike-single-ip-laptop-20261211T151726Z`. Mỗi bộ gồm summary, output verify, snapshot Prometheus theo cửa sổ của backend và k6, p95 theo URI và file mẫu lỗi đã lọc.

### Lịch sử smoke và PM-009

Dùng dashboard M4.3 với suất `019b76da-a800-7000-8100-00000000000a` và khung giờ của summary. Đối chiếu tỷ lệ cấp lượt từ `rate(ticketbox_queue_admitted_total{job="ticketbox-loadtest"}[15s])` với cấu hình ở đoạn có backlog. Đối chiếu Hikari active/pending, CPU backend và Docker, Redis reconnect/fail-open, độ trễ API và các percentile k6 qua Prometheus remote write. Bộ số liệu Prometheus mà Grafana dùng ghi nhận Hikari cao nhất 1/20 kết nối active, pending bằng 0 và CPU tiến trình backend cao nhất khoảng 21,1% trong các cửa sổ smoke. Không có dấu hiệu cạn Hikari ở độ phân giải scrape 5 giây. Trước bản sửa, p95 join và status tăng lên khoảng 6,15 giây khi Redis dừng và probe hold nhận 500 sau 7,66 giây. Ở lần chạy lại, p95 join và status xấp xỉ 1,38 giây, còn p95 ba probe hold là 1,81 giây. Redis dùng AOF, entry được probe giữ trạng thái admitted sau khi Redis lên lại.

Khi đọc RPS của storm, dùng số request tuyệt đối và thời lượng cạnh nhau vì đợt gửi webhook smoke chỉ kéo dài một phần giây. k6, backend, VM Docker và observability chia tài nguyên cùng máy. Khi có baseline laptop hoặc full, ghi điểm bão hòa từ thời điểm bắt đầu lỡ mốc poll hoặc tăng hàng chờ Hikari.

Ở spike laptop, mẫu CPU hệ thống chạm 100% lúc 11:51:35. CPU tiến trình backend đạt đỉnh 68,93% và bộ đếm Redis rate-limit fail-open đã tăng 7.355 ở mẫu 11:52:05, rồi tăng lên 59.635 ở cuối cửa sổ. Hikari active đạt tối đa 1/20, pending luôn bằng 0 ở độ phân giải 5 giây. Log k6 ghi timeout join và poll. Các quan sát chưa xác định thành phần gây bão hòa trên máy dùng chung. Snapshot hiện hành thiếu chuỗi độ dài hàng đợi, độ trễ API phía server và mã HTTP từng phản hồi. Độ trễ trong bảng lấy từ summary k6. Chưa có phép đo full để so sánh.

Sau ADR-011, hai snapshot có 26/73 và 23/73 mẫu CPU hệ thống đạt 100%. Hàng đợi đỉnh lần lượt 107 và 103. Mỗi lượt xử lý khoảng 1.400 RPS mà vẫn đạt AC10. CPU dùng chung tiếp tục giới hạn cách diễn giải kết quả laptop, nhất là khi so với full chưa đo.

Bằng chứng spike laptop nằm trong `test-results/load/` với tiền tố `spike-laptop-20261211T045100Z`, gồm summary JSON, kiểm tra SQL, kết quả verify sau lượt đo và snapshot Prometheus.

### Việc nên làm tiếp

Khi Redis dừng, p95 của probe `POST /holds` là 1,81 giây. Độ trễ tích lũy qua các thao tác Redis nối tiếp trong luồng giữ chỗ, gồm rate limit, kiểm tra idempotency và Lua. Mỗi lệnh Redis có thể chờ tới timeout 400 ms. Đề xuất circuit breaker cho Redis. Sau N lỗi liên tiếp, mở breaker trong vài giây để `POST /holds` và các thao tác bắt buộc cần Redis trả ngay `503 service_unavailable`. Rate limit tiếp tục fail-open theo ADR-009.

Đánh giá fallback giữ chỗ chỉ dùng PostgreSQL trong một phép đo riêng. Cách này có thể duy trì bán vé khi Redis gián đoạn, nhưng mọi request tranh vé sẽ đi vào PostgreSQL, tăng tranh chấp trên các dòng tồn kho và có thể làm cạn pool JDBC. Phép đo cần kiểm tra guard chống oversell, idempotency, giới hạn tải khi vào fallback và đối soát khi Redis phục hồi. Chính sách hiện tại từ chối giữ chỗ khi Redis gián đoạn.

Phân loại 635 phản hồi 5xx của spike laptop theo mã HTTP, route và nội dung Problem trước khi tiếp tục các lượt đo. [PM-009](../postmortems/PM-009-spike-laptop-5xx.md)

Điều tra đợt Redis timeout trong lượt một IP bằng cách đối chiếu lệnh Lettuce, tài nguyên container Redis và CPU từng tiến trình trong đúng cửa sổ phát sinh 503. Nếu cần đo lại để xác định tác động của CPU dùng chung, đối chiếu với k6 chạy trên máy riêng. Cả hai lượt hiện tại có EVAL/request bằng 0 và EVALSHA/request xấp xỉ 2. [PM-010](../postmortems/PM-010-spike-single-ip-redis-timeout.md)

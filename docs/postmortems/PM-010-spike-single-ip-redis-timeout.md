# PM-010 · Redis timeout khi poll trong spike laptop một IP

- **Ngày phát hiện** 2026-12-11 · **Milestone** M4.4 · **Mức độ** Trung bình · **Trạng thái** Chấp nhận (theo dõi)
- **Phát hiện bằng** `task load SCENARIO=spike PROFILE=laptop SINGLE_IP=true`

## Tóm tắt

Lượt đo trên SHA `f230df0344db18df851063df91c70d7097a4632e` ghi 1.049 HTTP 503 ở `GET /api/v1/queue/{queueId}` trong khoảng 22:20:18–22:20:20 (UTC+7). Counter k6 và backend khớp nhau. Cả 20 mẫu Problem có code `service_unavailable`, detail và `retryAfterSeconds` bằng 5.

## Ảnh hưởng

503 chiếm 0,213% trong 493.133 lượt poll. Kịch bản lỡ 1.867 mốc poll, có 0 timeout k6, 0 dropped iterations và 0 HTTP 500. AC10 PASS với p95 join 7,68 ms và 0 lỗi join. `task load:verify` PASS với 0 dòng oversell, 0 lần chuyển paid sai, 0 vé trùng và user dev 93 → 93. Lượt nhiều IP trên cùng SHA có 0 HTTP 503. Baseline dừng sau lượt một IP.

## Nguyên nhân gốc

Chưa xác định. Log backend lúc 22:20:18,379 (UTC+7) ghi `QueryTimeoutException: Redis command timed out` trong `QueueService.admit` qua Lettuce `EVALSHA`. Cùng đợt, rate limiter báo Redis không khả dụng và counter fail-open tăng 0 → 75. CPU hệ thống chạm 100% quanh đợt lỗi. Hikari pending và timeout đều bằng 0. Lượt này có 0 EVAL/request và 2,002 EVALSHA/request, trong khi lượt chẩn đoán PM-009 có 79,28 EVAL/request.

Snapshot Lettuce cũ cho thấy thời gian hoàn thành tối đa của cả `GET` và `EVALSHA` tăng từ khoảng 105–119 ms lúc 22:20:11 lên khoảng 595 ms ở mẫu 22:20:21. Thời gian đến byte phản hồi đầu gần bằng thời gian hoàn thành. Đây là độ trễ quan sát từ client Redis, gồm thời gian chờ và vận chuyển. Snapshot Prometheus cũ thiếu chuỗi latency phía Redis, counter persistence và CPU riêng của container Redis.

SLOWLOG đầu lượt chẩn đoán thứ nhất còn giữ 26 lệnh từ cửa sổ xảy ra lỗi gốc. Lệnh lâu nhất là `queue_status.lua` 55,563 ms lúc 22:20:17. `ratelimit.lua` đạt 49,337 ms và một GET đạt 45,182 ms lúc 22:20:14. SLOWLOG không có `queue_admit.lua` trong cửa sổ này. Cả GET đơn lẻ lẫn Lua đều chậm cùng đợt. Những mẫu đó chưa giải thích độ trễ ~595 ms nhìn từ Lettuce. SLOWLOG ghi thời gian thực thi từng lệnh và không ghi thời gian chờ trước khi xử lý hoặc gửi phản hồi. Latency monitor khi ấy đang tắt. Hiện vật nằm trong `test-results/load/spike-single-ip-laptop-20261211T153617Z-redis/before-slowlog.json`.

Giả thuyết đang theo dõi là một đợt chờ ở phía client hoặc đường mạng khi CPU máy chạm 100%. Luồng I/O Lettuce có thể bị chậm cấp CPU, hoặc chuyển tiếp giữa macOS và VM Docker Desktop bị trễ. Chênh lệch 55,56 ms phía Redis và khoảng 595 ms phía Lettuce ủng hộ giả thuyết này. Hai giá trị là cực đại trong cùng đợt, không ghép cặp từng request. Hai lượt đo lại không tái hiện 503, nên chưa phân biệt được hai khả năng.

Mở lại PM-010 nếu xuất hiện `503 service_unavailable` ngoài cửa sổ chaos dự kiến và cùng thời điểm SLOWLOG/LATENCY ghi Redis server từ 100 ms trở lên hoặc CPU máy chưa bão hòa. Khi thiếu dữ liệu đồng thời, ghi rõ phần còn thiếu trước khi quy lỗi cho môi trường đo.

### Phép đo chẩn đoán

Hai lượt trên SHA `aeb42c4e680a5ba6245c67e952d543c30d22b4cd` dùng fixture riêng. Thay đổi trong working tree chỉ phục vụ thu số liệu. Trước mỗi lượt, kiểm tra tiến trình `task dev` và kết nối đến DB dev. Redis dùng chung bật tạm `latency-monitor-threshold=50`, `slowlog-log-slower-than=10000`, `slowlog-max-len=1024` bằng CONFIG SET. Giá trị gốc là `0 / 10000 / 128`. Không ghi cấu hình xuống đĩa.

Lượt một IP từ 22:36:19 đến 22:42:27 (UTC+7) chạy 499.950 request, 1.400,37 RPS, p95 join 7,66 ms và p95 poll 20,81 ms. Không có 503, timeout k6, lỡ poll hay dropped iterations. Lettuce đo GET tối đa 216,93 ms và EVALSHA 219,45 ms. SLOWLOG có 18 mục mới, gồm một lệnh thu thập SLOWLOG. Lâu nhất là `ratelimit.lua` 31,49 ms. Không có sự kiện LATENCY. CPU Redis đỉnh 46,81% trong 111 mẫu Docker, CPU backend đỉnh 99,46% và CPU hệ thống chạm 100% ở 25/74 mẫu Prometheus. Redis ghi nhận 10 fork, 4 AOF rewrite, 6 RDB save, lần ghi lại AOF cuối mất 1 giây và delayed fsync không tăng. `task load:verify` PASS, user dev 93 → 93.

Bước khôi phục tự động ở lượt một IP ban đầu bỏ sót `slowlog-max-len` vì Compose đọc stdin của vòng lặp. Đã khôi phục từ file gốc bằng nhánh phục hồi của `task load` trước khi chuẩn bị lượt tiếp theo. `CONFIG GET` xác nhận đủ cả ba giá trị. Lỗi này xảy ra sau khi k6 kết thúc.

Lượt nhiều IP từ 22:49:20 đến 22:55:27 (UTC+7) chạy 499.950 request, 1.400,36 RPS, p95 join 6,83 ms và p95 poll 11,78 ms. Không có 503, timeout k6, lỡ poll hay dropped iterations. Lettuce đo GET tối đa 166,61 ms và EVALSHA 168,37 ms. SLOWLOG có 10 mục mới, lâu nhất là `ratelimit.lua` 24,72 ms. Không có sự kiện LATENCY. CPU Redis đỉnh 26,21% trong 112 mẫu Docker, CPU backend đỉnh 74,40% và CPU hệ thống chạm 100% ở 29/74 mẫu Prometheus. Redis ghi nhận 10 fork, 4 AOF rewrite, 6 RDB save, lần ghi lại AOF cuối hiển thị 0 giây và delayed fsync không tăng. `task load:verify` PASS, user dev 93 → 93. `config-after.txt` khớp `config-before.txt` ngay khi kết thúc lượt.

Hiện vật nằm trong `test-results/load/spike-single-ip-laptop-20261211T153617Z-redis/` và `test-results/load/spike-laptop-20261211T154917Z-redis/`. Mỗi thư mục có INFO đầu/cuối, mẫu persistence trong lượt, SLOWLOG đã che khóa, LATENCY LATEST và DOCTOR cùng HISTORY nếu có sự kiện, CPU container và snapshot Prometheus. Counter k6 đẩy mỗi giây, cả hai file `k6-503-by-second.tsv` chỉ có tiêu đề vì không có 503. CPU backend dùng Micrometer trên macOS. Lịch lấy mẫu Docker đặt 2 giây, khoảng cách thực tế chủ yếu 2–4 giây do `docker stats` cần thời gian lấy mẫu. Các mẫu này có thể bỏ sót đỉnh CPU ngắn.

### Kết luận theo từng nghi vấn

| Nghi vấn | Bằng chứng và kết luận |
| --- | --- |
| Lua hoặc tác vụ chạy lâu chặn Redis | SLOWLOG đợt gốc còn giữ lệnh Lua dài nhất 55,56 ms và GET 45,18 ms. Không có mẫu `queue_admit.lua` vượt 10 ms trong cửa sổ lỗi. Hai lượt mới có Lua tối đa 31,49 và 24,72 ms, không có sự kiện LATENCY từ 50 ms. Chưa có bằng chứng một script chặn Redis đủ lâu để giải thích timeout 400 ms. |
| Fork, AOF hoặc fsync | Cả hai lượt mới đều có rewrite và snapshot mà không trả 503. `aof_delayed_fsync` giữ 0. Thiếu số liệu persistence cùng giờ của đợt gốc nên chưa thể loại trừ một lần gián đoạn đĩa hoặc fork ngắn trong đợt đó. |
| Redis thiếu CPU vì máy bão hòa | CPU hệ thống chạm 100% trong đợt gốc và trong hai lượt mới. Lượt mới có CPU Redis đỉnh 46,81% và 26,21% theo Docker, chưa đo được thời gian Redis bị chờ cấp CPU. GET và EVALSHA cùng chậm trong đợt gốc, phù hợp với một gián đoạn chung trên đường Redis, VM hoặc Lettuce. Bão hòa CPU toàn máy riêng lẻ chưa đủ quy nguyên nhân. |
| Tác vụ nền dồn theo chu kỳ | Log gốc xác nhận QueueAdmitScheduler bị timeout ngay trong đợt 503. SLOWLOG gốc không ghi lệnh chậm có thể quy cho scheduler hoặc tác vụ đối soát trong cụm đó. Hai lượt mới không có đợt 503 để đối chiếu. Chưa có timestamp bắt đầu và kết thúc theo từng lượt chạy để kiểm chứng các chu kỳ 1, 15 và 30 giây trùng nhau. |

### Đường chạy Redis và giới hạn ở mỗi lần gọi

| Lua | Độ phức tạp | Phạm vi |
| --- | --- | --- |
| `queue_admit.lua` | O(k log N), N là độ dài ZSET chờ, k là số phần tử lấy ra | Mỗi vòng `ZPOPMIN` một phần tử. Dừng khi cấp đủ 200 lượt hợp lệ hoặc hàng cạn. Phần tử hết hạn hoặc mất entry không dùng quota. Giới hạn xấu nhất là toàn bộ N tại lúc bắt đầu script, không có trần riêng cho lượt bỏ qua. |
| `queue_join.lua` | O(log N) | Số cố định các lần `ZRANK`, `ZREM` và `ZADD`, thao tác một người mua. |
| `queue_status.lua` | O(log N) khi còn chờ, O(1) khi đã được cấp lượt | Đọc một entry, dùng `ZRANK` và có thể `ZREM` khi còn chờ. |
| `queue_configure.lua`, `resize.lua`, `reconcile.lua`, Lua gia hạn và nhả lease | O(1) | Số cố định thao tác trên cấu hình, counter hoặc khóa lease. |
| `ratelimit.lua` | O(B) với B bucket truyền vào, tối đa hai ở join và poll | Một vòng đọc và tối đa một vòng ghi bucket. |
| `hold.lua`, `release.lua` | O(T) với T hạng vé truyền vào | Hai lượt duyệt danh sách giữ chỗ và một lượt duyệt danh sách trả vé. |

Không có lệnh Redis `KEYS`, `SCAN` hay `ZRANGE` trong các script này. `KEYS` trong Lua là mảng khóa truyền vào. Script thu baseline dùng `SCAN` để đếm bucket IP sau lượt k6.

| Tác vụ | Chu kỳ | Khối lượng chạm Redis |
| --- | --- | --- |
| QueueAdmitScheduler | 1 giây, fixed rate | Lease và `SMEMBERS queue:open` đọc toàn bộ tập S suất mở. Mỗi suất chạy gia hạn lease và một `queue_admit.lua`. Tổng O(S + Σ k log N) thao tác theo kích thước dữ liệu. |
| QueueConfigReconcileJob | 30 giây, fixed rate | Đọc C cấu hình chưa hết hạn từ PostgreSQL, chạy các thao tác lease và một Lua cấu hình O(1) cho mỗi suất lấy được lease. Tổng O(C) lượt Redis. |
| Gauge số người chờ và tồn kho | 15 giây, fixed delay cho từng tác vụ | Gauge queue dùng `SMEMBERS` và một `ZCARD` cho mỗi suất. Gauge tồn kho đọc danh sách hạng từ PostgreSQL rồi chạy một GET cho mỗi hạng bán được. |
| JobRunr đối soát tồn kho | 30 giây trong loadtest | Một lệnh khởi tạo lượt, rồi GET và Lua O(1) cho từng hạng đủ điều kiện. PostgreSQL được đọc giữa các lần gọi Redis. |
| JobRunr quét hold | 15 giây, worker kiểm tra lịch mỗi 5 giây | Tối đa 500 hold hết hạn từ PostgreSQL mỗi lần quét. Các hold cần trả vé chạy Lua O(T) theo số hạng. Spike không tạo hold, order hay payment. |

## Cách sửa

Chưa sửa logic. Nếu tái hiện, đo thời gian Redis event loop, thời gian chờ lệnh Lettuce và độ trễ cấp CPU của VM/container để xác định đoạn gây timeout. Chạy đối chứng với k6 trên máy riêng và giữ tải, cấu hình AOF và lịch tác vụ như cũ.

Nếu xác nhận backlog hết hạn làm `queue_admit.lua` quét quá lâu, giới hạn số lần pop mỗi tick và ghi số mục cấp lượt/bỏ qua theo lượt gọi. Nếu xác nhận fork hoặc fsync trùng lỗi, đo thời gian ghi đĩa trước khi thử đổi lịch rewrite/snapshot hay thiết lập lưu bền. Nếu xác nhận tác vụ nền dồn cùng cửa sổ, thử lệch pha theo từng tác vụ và đo lại.

## Phòng ngừa

Dashboard bổ sung p50/p99/max Lettuce theo lệnh, thời gian dừng GC, CPU và thời lượng tác vụ nền. Log ghi thời điểm bắt đầu và kết thúc để đối chiếu với cụm 503. Mức INFO áp dụng cho tác vụ thành công chạy từ 100 ms trở lên theo `ticketbox.task-timing.log-threshold`. Tác vụ nhanh hơn ghi DEBUG, tác vụ lỗi ghi WARN. Metric thời lượng ghi mọi lần chạy. Java 21 và các binder hiện tại không xuất số virtual thread hoặc carrier. Đếm số mục xử lý theo tác vụ còn là một đề xuất nếu cần điều tra tiếp.

## Bài học

Counter HTTP từ hai phía, log backend và số liệu CPU giúp phân biệt timeout k6 với một đợt 503 từ backend. CPU bão hòa cùng thời điểm chưa đủ để xác định tác nhân khiến lệnh Redis quá hạn.

## Liên kết

- [Baseline và danh sách hiện vật](../loadtest/baseline.md#sha-hiện-tại)
- [PM-009](PM-009-spike-laptop-5xx.md)
- [Nhật ký M4.4](../../IMPLEMENTATION_PLAN.md#nhật-ký)

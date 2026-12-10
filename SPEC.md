# SPEC — Ticketbox Clone

> Tài liệu sản phẩm. Trả lời câu hỏi **làm gì** và **thế nào là xong**.
> Kiến trúc kỹ thuật xem `ARCHITECTURE.md`. Thứ tự làm việc xem `IMPLEMENTATION_PLAN.md`. Quy tắc cho AI agent xem `AGENTS.md`.
> Mọi tính năng không có trong file này là **ngoài phạm vi**. Agent không tự thêm.

## 1. Mục tiêu

Dự án là một bản clone nền tảng bán vé sự kiện (tương tự ticketbox.vn) để **học tập**. Trọng tâm là bài toán khó nhất của bán vé: mở bán sự kiện "hot", hàng chục nghìn người vào cùng lúc mà **không bán trùng vé (oversell)**. Giao diện và số lượng tính năng chỉ là phần phụ.

Các concept kỹ thuật cần luyện:

- **Concurrency và tính nhất quán:** giữ chỗ (hold) có TTL, khoá atomic trên Redis bằng Lua, guard ở tầng DB để chống oversell.
- **Virtual waiting room:** hàng đợi chặn trước luồng ghi, cấp token vào cửa theo tốc độ cố định.
- **Thanh toán an toàn:** idempotency key, webhook, state machine của đơn hàng.
- **Event-driven:** outbox (Spring Modulith Event Publication Registry), delayed job (JobRunr).
- **Bảo mật vé:** QR ký số Ed25519, check-in offline-first.
- **Vận hành:** load test (k6), observability, chống bot.
- **Kiến trúc:** modular monolith trong đó các core nóng được tách tường minh, sẵn sàng chuyển sang Go (Gin + gRPC).

## 2. Vai trò

| Vai trò | Mô tả |
|---|---|
| Buyer | Người mua vé. Đăng nhập bằng email OTP, thêm Google ở V2 |
| Organizer (BTC) | Ban tổ chức: tạo sự kiện, cấu hình vé, xem doanh thu. Phải được Admin duyệt |
| Staff | Nhân viên check-in tại cổng, thuộc một Organizer |
| Admin | Quản trị nền tảng: duyệt Organizer và sự kiện, xử lý người dùng |

## 3. Phạm vi chức năng theo phase

| Vai trò | Chức năng | Mô tả ngắn | Phase |
|---|---|---|---|
| Buyer | Đăng ký / đăng nhập | Email + OTP | MVP |
| Buyer | Duyệt & tìm sự kiện | Trang chủ theo danh mục, lọc theo thành phố, ngày, giá; full-text search | MVP |
| Buyer | Trang chi tiết sự kiện | Mô tả, địa điểm, các suất diễn, hạng vé, trạng thái còn/hết vé | MVP |
| Buyer | Chọn hạng vé (General Admission) | Chọn số lượng theo hạng, giới hạn tối đa mỗi đơn | MVP |
| Buyer | Giữ chỗ + đồng hồ đếm ngược | Hold 10 phút, hết giờ tự nhả | MVP |
| Buyer | Thanh toán | Mock gateway có webhook | MVP |
| Buyer | Vé của tôi | Danh sách vé, QR code, gửi kèm email | MVP |
| Buyer | Phòng chờ ảo | Xếp hàng khi suất diễn bật hàng đợi, hiển thị vị trí và thời gian chờ ước tính | MVP (Phase 4) |
| Organizer | Hồ sơ BTC | Đăng ký, chờ Admin duyệt | MVP |
| Organizer | Tạo / sửa sự kiện | Thông tin, ảnh, địa điểm, nhiều suất diễn | MVP |
| Organizer | Cấu hình hạng vé | Giá, số lượng, giờ mở/đóng bán, giới hạn mỗi đơn | MVP |
| Organizer | Dashboard bán vé | Doanh thu, số vé bán theo hạng, danh sách người mua | MVP |
| Staff | PWA quét QR | Quét camera, báo hợp lệ / đã dùng / sai sự kiện | MVP |
| Staff | Check-in offline | Tải manifest trước, đồng bộ theo lô khi có mạng | MVP (Phase 3) |
| Admin | Duyệt BTC & sự kiện | Duyệt trước khi sự kiện được public | MVP |
| Buyer | Đăng nhập Google | Google OAuth | V2 |
| Buyer | Chọn ghế trên seatmap | Sơ đồ SVG, khoá từng ghế realtime | V2 |
| Buyer | Mã giảm giá | Voucher theo sự kiện, giới hạn số lượt | V2 |
| Buyer | Thanh toán thật (sandbox) | VNPay sandbox | V2 |
| Organizer | Tạo seatmap | Upload hoặc vẽ sơ đồ, gán ghế cho hạng vé | V2 |
| Organizer | Analytics realtime | Biểu đồ bán theo phút trong lúc mở bán | V2 |
| Organizer | Quản lý staff | Mời staff, phân công cổng | V2 |
| Admin | Quản lý người dùng, hoàn tiền | Khoá tài khoản, hoàn tiền thủ công | V2 |
| Buyer | Tặng / chuyển vé | Chuyển quyền sở hữu, QR cũ bị vô hiệu | V3 |
| Buyer | Bán lại vé (resale) | Niêm yết với giá trần bằng giá gốc, nền tảng làm trung gian | V3 |
| Buyer | Wishlist, thông báo mở bán | Lưu sự kiện, nhận email khi tới giờ mở bán | V3 |
| Organizer | Xuất báo cáo, đối soát | Export CSV, đối soát với cổng thanh toán | V3 |
| Admin | Cấu hình phí nền tảng | Phí dịch vụ theo % hoặc cố định | V3 |
| Admin | Chống gian lận | Phát hiện bot, giới hạn theo IP / thiết bị | V3 |

**Agent chỉ làm các chức năng thuộc phase đang được giao trong `IMPLEMENTATION_PLAN.md`.**

## 4. User flows

### F1. Mua vé General Admission (happy path)

1. Buyer mở trang sự kiện (SSR/ISR, không chạm DB mỗi request).
2. Nếu suất diễn bật hàng đợi (`queue_enabled = true`): Buyer bấm "Mua vé" → vào phòng chờ → thấy vị trí, poll mỗi 3 giây → đến lượt thì nhận `queueToken` (hạn 10 phút).
3. Buyer chọn hạng vé và số lượng → `POST /holds` → nhận `holdId` và `expiresAt`, UI hiện đồng hồ đếm ngược 10 phút.
4. Buyer bấm thanh toán → `POST /orders` → được chuyển tới trang thanh toán (mock).
5. Cổng thanh toán gọi webhook → order chuyển `paid` → vé được phát hành bất đồng bộ.
6. Buyer quay về trang kết quả, poll `GET /orders/{id}` tới khi `paid`, rồi thấy vé trong "Vé của tôi" và nhận email có QR.

### F2. Hold hết hạn

1. Buyer giữ chỗ nhưng không thanh toán trong 10 phút.
2. Job `releaseHold` chạy đúng hạn, trả vé về kho (Redis và DB), order (nếu có) chuyển `expired`.
3. Nếu Buyer bấm thanh toán sau khi hết hạn: API trả lỗi `hold_expired`, UI quay về bước chọn vé.

### F3. Organizer tạo sự kiện

1. Organizer (đã được duyệt) tạo sự kiện → trạng thái `draft`.
2. Thêm suất diễn, hạng vé, ảnh → gửi duyệt → `review`.
3. Admin duyệt → `published`, sự kiện xuất hiện trên trang chủ và trong tìm kiếm.
4. Sau giờ mở bán của bất kỳ hạng vé nào: không được giảm `total_qty` xuống dưới `sold_qty + held_qty`, không được đổi giá.

### F4. Check-in

1. Trước giờ diễn, Staff mở PWA, tải manifest và public key của suất diễn.
2. Staff quét QR → PWA xác thực chữ ký offline → kiểm tra trong manifest → báo kết quả: **Hợp lệ** / **Đã dùng** / **Sai suất diễn** / **Không hợp lệ**.
3. Khi có mạng, PWA gửi các lượt quét theo lô lên server.

## 5. Edge cases bắt buộc xử lý

| # | Tình huống | Hành vi mong đợi |
|---|---|---|
| E1 | Nhiều người cùng giữ những vé cuối cùng | Đúng số vé còn lại được hold thành công; những người còn lại nhận `sold_out`. Không bao giờ âm kho |
| E2 | Redis mất hoặc lệch số với DB | Guard trong câu `UPDATE` ở DB vẫn chặn oversell. Job đối soát đồng bộ lại Redis từ DB |
| E3 | Webhook thanh toán bị gửi nhiều lần, hoặc lệch thứ tự | Xử lý idempotent theo `provider_txn_id`. Không phát hành vé hai lần |
| E4 | Webhook "thành công" đến **sau** khi hold đã hết hạn | Nếu vé còn: cấp lại hold và xác nhận. Nếu hết vé: order chuyển `refund_required`, ghi log cho Admin. Không oversell |
| E5 | Client bấm "Giữ chỗ" / "Thanh toán" hai lần (double click, retry mạng) | Cùng `Idempotency-Key` trả cùng kết quả, không tạo hold/order thứ hai |
| E6 | Vượt giới hạn vé mỗi đơn hoặc mỗi người | Trả `limit_exceeded`, hiển thị giới hạn ngay trên UI **trước** khi chọn |
| E7 | `queueToken` hết hạn, bị giả, hoặc dùng cho suất khác | Trả `403 queue_token_invalid`, đưa Buyer về phòng chờ |
| E8 | Một vé được quét ở hai máy khi cả hai offline | Sau khi đồng bộ: lượt quét có `scanned_at` sớm nhất thắng, lượt còn lại ghi log `duplicate` |
| E9 | QR bị chỉnh sửa hoặc làm giả | Chữ ký Ed25519 sai → **Không hợp lệ** |
| E10 | Organizer sửa hạng vé khi đang mở bán | Chặn giảm `total_qty` dưới số đã bán + đang giữ; chặn đổi giá |
| E11 | Sự kiện bị huỷ sau khi đã bán vé | Ngoài phạm vi MVP: chỉ chuyển trạng thái `cancelled`, ẩn khỏi trang chủ, chặn mua mới |
| E12 | Bot spam `queue/join` | Turnstile + rate limit theo IP/user → `429` |

## 6. Acceptance criteria

### Chức năng
- [ ] AC1: Một Buyer chạy trọn F1 từ trang chủ tới khi nhận email có QR, trên môi trường `docker compose`.
- [ ] AC2: F2 — vé quay lại kho trong vòng **30 giây** sau `expiresAt`.
- [ ] AC3: F3 — sự kiện chỉ hiện trên trang chủ sau khi Admin duyệt.
- [ ] AC4: F4 — tắt mạng thiết bị vẫn quét được vé; kết quả hiển thị dưới **300 ms**.
- [ ] AC5: Mọi edge case E1–E10 và E12 có test tự động tương ứng.

### Tính nhất quán (kiểm bằng test + SQL sau load test)
- [ ] AC6: Test đồng thời: **500 request tranh 50 vé → đúng 50 hold thành công**.
- [ ] AC7: Sau mọi load test: `SELECT id FROM inventory.ticket_types WHERE sold_qty + held_qty > total_qty;` trả **0 dòng**.
- [ ] AC8: Số dòng `tickets` của mỗi hạng vé bằng `sold_qty` của hạng đó.
- [ ] AC9: Gửi mỗi webhook 3 lần → 0 đơn xử lý hai lần, 0 vé phát hành trùng.

### Hiệu năng (mục tiêu tự đặt trên 1 máy/VPS, chỉnh theo cấu hình)
Kịch bản: 5.000 vé, 20.000 người dùng ảo vào trong 60 giây.
- [ ] AC10: `queue/join` p95 < 200 ms, tỉ lệ lỗi < 0,5%.
- [ ] AC11: `POST /holds` p95 < 300 ms khi có hàng đợi.
- [ ] AC12: Kill Redis giữa chừng: hệ thống được phép trả lỗi nhưng **không oversell** (AC7 vẫn đúng).
- [ ] AC13: Dashboard Grafana hiển thị RPS, độ dài hàng đợi, tồn kho còn lại, lỗi theo endpoint.

### Kiến trúc
- [ ] AC14: `ApplicationModules.verify()` và ArchUnit pass trong CI.
- [ ] AC15: Không module nào import package `internal` của core nóng.
- [ ] AC16 (Phase 6): bộ test concurrency của Inventory vẫn pass khi chạy qua adapter gRPC tới service Go.

## 7. Ngoài phạm vi (OUT OF SCOPE)

Agent **không** được tự làm các mục sau, kể cả khi thấy "tiện thì làm luôn":

- Thanh toán bằng tiền thật; lưu thông tin thẻ.
- Hoá đơn điện tử, thuế, quy định pháp lý về bán lại vé.
- Hoàn tiền tự động (chỉ có hoàn tiền thủ công ở V2).
- Ứng dụng mobile native (iOS/Android). Chỉ có web và PWA.
- Đa ngôn ngữ (i18n). Giao diện chỉ tiếng Việt.
- Đa tiền tệ. Chỉ VND.
- Gợi ý sự kiện bằng AI, chatbot, recommendation.
- Mạng xã hội, bình luận, đánh giá sự kiện, TicketStars, bình chọn.
- Live streaming, vé sự kiện online.
- Microservice trước Phase 6. Kubernetes trước khi có số đo load test.
- Bất kỳ chức năng nào thuộc V2/V3 khi đang làm MVP.

Nếu một task có vẻ cần tới mục ngoài phạm vi: **dừng lại, ghi vào phần "Câu hỏi mở" của `IMPLEMENTATION_PLAN.md`**, không tự quyết.

## 8. Lịch sử thay đổi

- CR-001 · 2026-12-04 · Bỏ Google OAuth khỏi MVP (chuyển V2); sắp lại Phase 1: M1.4 trước M1.3, hạng vé chuyển sang M2.1.
- CR-003 · 2026-12-10 · E7 trả 403 thay 401; API hàng đợi: POST /showtimes/{id}/queue/join, GET /queue/{queueId}; RPC Join/GetStatus/ConfigureShowtime, bỏ ValidateToken (xác thực token không trạng thái qua JWKS).

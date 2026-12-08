# UI SPEC — Ticketbox Clone (VéHub)

> Đặc tả giao diện đã được duyệt, chuyển từ design canvas "Ticketbox Clone — Layout FE dự kiến".
> Agent dựng UI **theo file này**. Ảnh chụp từng màn ở `docs/design/screens/`, mã nguồn mockup ở `docs/design/source/`.
> Chức năng và edge case vẫn theo `SPEC.md`; route và vị trí file theo `CODEBASE.md`. Khi mâu thuẫn: `SPEC.md` > `UI_SPEC.md` > ảnh mockup.

## 0. Cách dùng tài liệu này

- Mỗi màn ghi rõ **milestone** làm nó. Chỉ dựng màn (hoặc phần màn) thuộc milestone đang làm.
- `docs/design/source/*.dc.html` là **mockup tham chiếu**, không phải code để chép. Chúng dùng một runtime riêng (`support.js`, `<x-dc>`, `<sc-for>`, `{{...}}`) không có trong dự án. Chỉ lấy màu, khoảng cách, bố cục, chữ hiển thị; viết lại bằng React + Tailwind + component trong `packages/ui`.
- Chữ trong ngoặc vuông như `[Tên sự kiện]`, `[GIÁ]` là **dữ liệu thật lấy từ API**, không phải chữ cố định.
- Phần có nhãn `V2` / `V3` trên mockup: hiển thị đúng như mockup (nút bị tắt kèm nhãn), **không** làm chức năng.
- Không thêm màn, thêm khối hay đổi bố cục ngoài tài liệu này. Cần thay đổi → ghi vào "Câu hỏi mở".

## 1. Design tokens

Khai báo **một lần** trong `packages/config` (Tailwind preset) và dùng qua class, không viết mã màu rải rác trong component.

### 1.1 Màu

| Token | Giá trị | Dùng cho |
|---|---|---|
| `bg` | `#F8FAFC` | Nền trang |
| `surface` | `#FFFFFF` | Thẻ, header, panel |
| `border` | `#E5E7EB` | Viền thẻ, đường kẻ |
| `border-strong` | `#D1D5DB` | Viền input, nút phụ |
| `ink` | `#111827` | Chữ chính |
| `ink-2` | `#374151` | Chữ menu, nội dung phụ |
| `muted` | `#4B5563` | Chữ phụ, nhãn (đạt 4.5:1 trên nền trắng) |
| `disabled` | `#6B7280` | Chữ của nút/tuỳ chọn bị tắt |
| `primary` | `#4F46E5` | Nút chính, viền được chọn, thanh tiến độ |
| `primary-ink` | `#4338CA` | Link, nhãn danh mục |
| `primary-soft` | `#EEF2FF` | Nền mục đang chọn |
| `hero` | `#1E1B4B` | Nền ảnh bìa khi chưa có ảnh |
| `success` / `success-soft` | `#15803D` / `#DCFCE7` (chữ trên nền soft: `#14532D`) | Còn vé, hợp lệ, thanh toán xong |
| `warning` / `warning-soft` | `#92400E` / `#FEF3C7` (chữ trên nền soft: `#78350F`) | Sắp hết, đếm ngược, sắp mở bán |
| `danger` / `danger-soft` | `#B91C1C` / `#FEE2E2` | Hết vé, từ chối, lỗi |
| `admin-nav` | `#111827` | Nền menu bên của BTC |
| `checkin-bg` | `#0B1020` | Nền PWA check-in (giao diện tối) |

### 1.2 Chữ

- Font: **Be Vietnam Pro** (400, 500, 600, 700) qua `next/font/google`; fallback `system-ui, sans-serif`.
- Cỡ chữ: 12 (nhãn nhỏ) · 13 · 14 (mặc định UI) · 15 (nội dung) · 16 · 18 (tiêu đề khối) · 20 · 24 (tiêu đề mục) · 26–28 (tiêu đề trang) · 32–34 (tiêu đề sự kiện).
- Số có định dạng `tabular-nums` cho đồng hồ đếm ngược, mã vé, bảng số liệu.
- Tiền: `1.250.000 đ` (dấu chấm phân nghìn, `đ` cuối). Ngày giờ: `Thứ Bảy, 20/12 · 19:30`.

### 1.3 Khoảng cách, bo góc, kích thước

- Lưới khoảng cách bội số 4: 4, 8, 12, 14, 16, 20, 24, 28, 36, 48.
- Bo góc: 8 (input, nút nhỏ) · 10 (nút) · 12–14 (thẻ) · 16 (khối lớn, ảnh bìa) · 999 (chip, badge).
- Nội dung trang: `max-width: 1200px`, padding ngang 24px.
- **Vùng bấm tối thiểu 44×44px** (nút, stepper, tab).
- Không dùng gradient, bóng đổ đậm, emoji. Icon: SVG nét (stroke 2), có `aria-hidden` khi chỉ để trang trí.

## 2. Component dùng chung (`packages/ui`)

| Component | Mô tả | Biến thể / trạng thái |
|---|---|---|
| `Button` | Nút | `primary` (nền primary, chữ trắng), `secondary` (viền border-strong), `danger-outline`, `success`; `disabled` (nền `#F9FAFB`, chữ disabled) |
| `Badge` | Nhãn tròn | `success`, `warning`, `danger`, `info` (primary-soft) |
| `Chip` | Lọc danh mục | thường / đang chọn |
| `Card` | Khung surface + viền + bo 14 | — |
| `Field` | `label` + `input`/`select`/`textarea` | lỗi (viền danger + dòng lỗi) |
| `QuantityStepper` | Nút − / số / + (44px) | tắt khi hết vé hoặc chạm giới hạn |
| `Tabs` | `role="tablist"` | — |
| `Stat` | Ô chỉ số: nhãn, giá trị, ghi chú | — |
| `ProgressBar` | `role="progressbar"` có `aria-valuenow` | — |
| `CountdownBanner` | Dải vàng, `role="timer"` | sắp hết giờ (< 1 phút) đổi sang danger |
| `ImagePlaceholder` | Ô màu `hero` + chữ mô tả | dùng khi sự kiện chưa có ảnh |
| `SiteHeader` | Logo + tìm kiếm + menu | biến thể `minimal` (logo + thông tin suất, dùng ở Queue/Checkout) |
| `AppShell` | Menu bên + nội dung | `org` (menu tối), `admin` (menu sáng) |

Thông báo lỗi từ API (RFC 9457) hiển thị qua `lib/problem.ts` → chuỗi tiếng Việt theo `code`: `sold_out` "Hạng vé này đã hết", `hold_expired` "Đã hết thời gian giữ vé", `limit_exceeded` "Vượt quá số vé cho phép mỗi đơn", `queue_token_invalid` "Phiên chờ đã hết hạn, vui lòng vào lại hàng đợi".

## 3. Đặc tả từng màn

### 3.1 Trang chủ — `apps/web/src/app/(buyer)/page.tsx` · M0.5 (khung) + M1.3 (dữ liệu)

Mockup: `source/Main.dc.html` · ảnh `screens/01-trang-chu.png`

- **SiteHeader**: logo "VéHub" → `/`; ô tìm kiếm (placeholder "Tìm sự kiện, nghệ sĩ, địa điểm") → `/search?q=`; link "Vé của tôi", "Dành cho BTC", nút "Đăng nhập" (khi đã đăng nhập: tên người dùng). Dòng chip danh mục: Tất cả, Nhạc sống, Sân khấu & kịch, Hội thảo, Thể thao, Khác.
- **Sự kiện nổi bật**: ảnh bìa trái, phải gồm badge thời điểm mở bán, tên, địa điểm · thành phố · ngày, giá "Từ ...", nút "Xem chi tiết" và "Nhắc tôi khi mở bán" (V3: tắt).
- **Sự kiện sắp diễn ra**: tiêu đề + 3 bộ lọc (Thành phố, Thời gian, Giá) → query của `GET /events`. Lưới thẻ `auto-fill, minmax(260px, 1fr)`; mỗi thẻ: ảnh 150px, danh mục (chữ hoa), tên, ngày · giờ · thành phố, giá từ, trạng thái (Đang mở bán: success · Mở bán dd/mm: warning · Hết vé: danger). Cả thẻ là link tới `/events/{slug}`.
- **Footer**: "VéHub — dự án học tập, không bán vé thật" + liên kết chính sách.
- Trạng thái: đang tải (skeleton thẻ), rỗng ("Chưa có sự kiện phù hợp"), lỗi API.
- **M0.5 chỉ làm**: SiteHeader, khung trang rỗng, footer, và ô trạng thái backend (`/healthz`). Phần sự kiện làm ở M1.3.

### 3.2 Chi tiết sự kiện — `(buyer)/events/[slug]/page.tsx` · M1.3 (hiển thị) + M2.6 (chọn vé)

Mockup: `source/EventDetail.dc.html` · ảnh `screens/02-chi-tiet.png`

- Breadcrumb; ảnh bìa cao 320px; danh mục, tên (h1), địa điểm, ban tổ chức.
- Bố cục 2 cột: nội dung (`flex: 999 1 560px`) + thẻ "Đơn của bạn" bên phải (`flex: 1 1 300px`, sticky). Ở màn hẹp, thẻ đơn xuống dưới.
- **Chọn suất diễn**: các nút suất (ngày + giờ); suất đang chọn viền primary 2px nền primary-soft.
- **Thông báo bắt buộc trước khi chọn vé** (SPEC E6): dải warning "Suất này mở bán lúc ... và có phòng chờ. Tối đa N vé mỗi đơn." — N lấy từ `max_per_order`.
- **Bảng hạng vé**: tên + mô tả, giá, trạng thái (Còn vé / Sắp hết / Hết vé), `QuantityStepper`. Sắp hết khi số vé còn lại lớn hơn 0 và không quá 10% tổng số vé hoặc không quá 5 vé. Hết vé → stepper tắt. Tổng số vé chạm giới hạn → nút + tắt.
- Thẻ "Đơn của bạn": các dòng hạng × số lượng, phí dịch vụ, tổng; nút "Mua vé" → nếu `queue_enabled` thì `/queue/{showtimeId}`, ngược lại gọi `POST /holds` rồi tới `/checkout/{holdId}`. Ghi chú "Vé được giữ 10 phút sau khi chọn".
- Khối Giới thiệu, Địa điểm (ô bản đồ), Chính sách vé.
- Số lượng còn vé đọc từ `GET /showtimes/{id}/availability`, làm mới mỗi 5 giây khi đang trong giờ mở bán.

### 3.3 Phòng chờ ảo — `(buyer)/queue/[showtimeId]/page.tsx` · M4.1

Mockup: `source/Queue.dc.html` · ảnh `screens/03-phong-cho.png`

- `SiteHeader minimal`: logo + "[Tên sự kiện] · [suất]".
- Thẻ trung tâm (max-width 720px): badge "Phòng chờ", tiêu đề "Bạn đang trong hàng đợi", mô tả "Giữ trang này mở... Tải lại trang không làm mất chỗ".
- 3 ô `Stat`: Vị trí của bạn, Người phía trước, Chờ ước tính. `ProgressBar` + dòng "Cập nhật mỗi 3 giây".
- Poll `GET /queue/{queueId}` mỗi 3 giây. Khi nhận `queueToken` → lưu token, chuyển sang bước chọn vé (về trang chi tiết ở chế độ đã vào cửa, hoặc thẳng `POST /holds` nếu đã chọn sẵn).
- 2 thẻ thông tin: "Khi đến lượt" (10 phút để hoàn tất), "Giới hạn mua".
- Nút "Mô phỏng: đến lượt" trên mockup **chỉ có ở môi trường dev** (`NODE_ENV !== 'production'`).
- Lỗi `queue_token_invalid` ở bước sau → quay lại trang này (SPEC E7).

### 3.4 Giữ chỗ & thanh toán — `(buyer)/checkout/[holdId]/page.tsx` · M2.6

Mockup: `source/Checkout.dc.html` · ảnh `screens/04-thanh-toan.png`

- Header có thanh bước: 1. Chọn vé ✓ · 2. Thông tin & thanh toán (đang ở) · 3. Nhận vé.
- `CountdownBanner` toàn chiều ngang: "Vé của bạn đang được giữ..." + đồng hồ mm:ss tính từ `expiresAt` của hold. Về 0 → hiện thông báo `hold_expired`, nút "Chọn lại vé" về trang chi tiết (SPEC F2).
- Cột trái: thẻ "Thông tin người nhận vé" (Họ và tên, Số điện thoại, Email nhận vé — chỉ đọc từ `/me`, ghi chú “Vé gửi tới email tài khoản”); thẻ "Phương thức thanh toán": "Cổng thanh toán thử nghiệm" (chọn sẵn) và "VNPay (sandbox) · Có ở V2" (tắt).
- Cột phải "Tóm tắt đơn": ảnh nhỏ + tên + suất + địa điểm, các dòng vé, phí, tổng; nút "Thanh toán" (`POST /orders` kèm `Idempotency-Key` sinh một lần cho mỗi hold) → chuyển tới `paymentUrl`; nút "Huỷ giữ chỗ" (`DELETE /holds/{id}`) → về trang chi tiết.
- Nút "Thanh toán" tắt và hiện trạng thái đang xử lý sau lần bấm đầu (SPEC E5).
- Trang kết quả `orders/[id]/result`: poll `GET /orders/{id}` tới khi `paid` → chuyển `/me/tickets`; `expired`/lỗi → thông báo tương ứng.

### 3.5 Vé của tôi — `(buyer)/me/tickets/page.tsx` · M2.5

Mockup: `source/MyTickets.dc.html` · ảnh `screens/05-ve-cua-toi.png`

- Banner success "Thanh toán thành công." — chỉ hiện khi quay về với query `?paid=1`. Trong lúc chờ vé, hiện "Đang phát hành vé…" và làm mới mỗi 2 giây, tối đa 30 giây.
- Tiêu đề + `Tabs`: Sắp diễn ra / Đã qua.
- Mỗi vé một thẻ ngang: trái (badge trạng thái: Hợp lệ / Đã dùng / Đã chuyển; tên sự kiện; lưới 2 cột: Suất diễn, Hạng vé, Địa điểm, Mã vé; nút "Tải vé (PDF)" và "Tặng vé · V3" bị tắt); phải (đường kẻ đứt, mã QR 160px từ `qr_payload`, chú thích "Đưa staff quét tại cổng").
- Tải vé (PDF) · V2, nút tắt trong MVP.
- QR render ở client từ payload JWS (thư viện QR, không gọi dịch vụ ngoài).

### 3.6 Dashboard BTC — `(organizer)/org/showtimes/[id]/stats/page.tsx` · M1.4 (khung + menu) + milestone dashboard (số liệu)

Mockup: `source/OrgDashboard.dc.html` · ảnh `screens/06-btc-dashboard.png`

- `AppShell org`: menu tối bên trái — Sự kiện của tôi, Dashboard suất diễn, Hạng vé, Người mua, Staff check-in · V2 (tắt), Hồ sơ BTC. Màn hẹp: menu xếp lên trên.
- Đầu trang: tên sự kiện, trạng thái (Nháp / Chờ duyệt / Đã duyệt · Đang mở bán), chọn suất diễn, nút "+ Tạo sự kiện".
- 4 `Stat`: Doanh thu, Vé đã bán, Đang giữ chỗ, Còn lại.
- Bảng "Bán vé theo hạng": Hạng, Giá, Tổng, Đã bán, Đang giữ, Còn lại, Tiến độ (`ProgressBar` = (đã bán + đang giữ)/tổng). Badge warning khi đang mở bán: "không giảm số lượng dưới số đã bán + đang giữ, không đổi giá" (SPEC E10).
- Bảng "Người mua gần đây": Mã đơn, Người mua (**tên và email che bớt**), Vé, Tổng, Trạng thái; nút "Xuất CSV · V3" tắt.
- Bảng rộng nằm trong khung `overflow-x: auto`.

### 3.7 Admin — Duyệt — `(admin)/admin/events/page.tsx` · M1.5

Mockup: `source/Admin.dc.html` · ảnh `screens/07-admin.png`

- `AppShell admin`: menu sáng — Duyệt ban tổ chức (badge số chờ), Duyệt sự kiện (badge), Người dùng · V2 (tắt), Audit log.
- Hai cột: danh sách chờ duyệt (mỗi dòng là `button`: tên, BTC, thời gian gửi; dòng đang chọn nền primary-soft) + panel chi tiết (ảnh bìa, tên, `dl` thông tin: Ban tổ chức, Suất diễn, Hạng vé, Phòng chờ; ô "Ghi chú (bắt buộc khi từ chối)"; nút "Duyệt và công khai" (success) và "Từ chối" (danger-outline)).
- Từ chối khi ghi chú rỗng → lỗi tại ô ghi chú. Dòng chú thích "Mọi lần duyệt hoặc từ chối được ghi vào audit log".
- Màn duyệt ban tổ chức (`/admin/organizers`) dùng cùng bố cục.

### 3.8 PWA check-in — `apps/checkin/src/app/scan/[showtimeId]/page.tsx` · M3.2

Mockup: `source/Checkin.dc.html` · ảnh `screens/08-checkin.png` (khung điện thoại 390×844)

- Giao diện **tối** (nền `checkin-bg`), tối ưu cho cổng soát vé.
- Đầu màn: tên sự kiện, suất · cổng · tên staff; badge "Ngoại tuyến" (warning) / "Trực tuyến" (success).
- Dòng trạng thái: số vé trong manifest + thời điểm tải; số lượt chờ đồng bộ.
- Khung camera cao ~290px với ô ngắm 190px.
- Thẻ kết quả `role="status"`, chữ lớn, màu nền theo kết quả: **Hợp lệ** (xanh, "Hạng · mã vé · Mời vào"), **Đã dùng** (cam, thời điểm và cổng đã quét), **Sai suất diễn** (vàng đậm), **Không hợp lệ** (đỏ, "Chữ ký QR sai"). Kèm rung/âm báo khác nhau cho hợp lệ và không hợp lệ.
- Danh sách "Lượt quét gần đây" (3–5 dòng), nút "Đồng bộ khi có mạng" cao 52px ở đáy.

## 4. Hành vi chung

- **Responsive**: mọi trang web chạy được ở 375px. Hai cột xếp thành một cột; menu bên xếp lên trên; thanh công cụ xuống dòng; bảng cuộn ngang trong khung riêng.
- **Truy cập**: dùng thẻ thật (`button`, `a`, `label` + `input`); `aria-label` cho nút chỉ có icon (stepper − / +); tương phản chữ ≥ 4.5:1; màu trạng thái luôn kèm chữ, không chỉ dựa vào màu.
- **Đang tải / rỗng / lỗi**: mỗi khối có dữ liệu từ API có đủ 3 trạng thái này.
- **Không** thêm hiệu ứng chuyển động ngoài chuyển trạng thái nút và thanh tiến độ.

## 5. Bảng đối chiếu màn ↔ milestone

| Màn | Route | Milestone |
|---|---|---|
| SiteHeader, footer, khung trang chủ, ô trạng thái `/healthz` | `(buyer)/layout.tsx`, `(buyer)/page.tsx` | M0.5b |
| Design tokens, `packages/ui` cơ bản (Button, Badge, Card, Field) | `packages/config`, `packages/ui` | M0.5b |
| Trang chủ có dữ liệu, tìm kiếm | `(buyer)/page.tsx`, `(buyer)/search` | M1.3, M1.6 (giá, lọc giá, Hết vé: M2.1) |
| Chi tiết sự kiện (hiển thị) | `(buyer)/events/[slug]` | M1.3 (khối hạng vé: M2.1) |
| Đăng nhập | `(auth)/login` | M1.1 |
| Khung BTC + tạo/sửa sự kiện | `(organizer)/org/...` | M1.4 |
| Admin duyệt | `(admin)/admin/...` | M1.5 |
| Vé của tôi | `(buyer)/me/tickets` | M2.5 |
| Chọn vé, checkout, trang kết quả | `events/[slug]`, `checkout/[holdId]`, `orders/[id]/result` | M2.6 |
| Dashboard BTC có số liệu | `(organizer)/org/showtimes/[id]/stats` | M2.7 (mới) |
| PWA check-in | `apps/checkin` | M3.2 |
| Phòng chờ ảo | `(buyer)/queue/[showtimeId]` | M4.1 |

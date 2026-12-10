# UI SPEC — Ticketbox Clone (VéHub)

> Đặc tả giao diện đã được duyệt. Bản hiện hành: **CR-002 (2026-12-08)**, phong cách lấy cảm hứng từ Airbnb, thay cho bộ layout đầu tiên.
> Agent dựng UI **theo file này**. Ảnh chụp từng màn ở `docs/design/screens/`. Bản xuất từ Stitch (nếu có) ở `docs/design/stitch/` (`DESIGN.md`, `tailwind.config.js`, `components/*.html`).
> Chức năng và edge case vẫn theo `SPEC.md`; route và vị trí file theo `CODEBASE.md`. Khi mâu thuẫn: `SPEC.md` > `UI_SPEC.md` > ảnh mockup.

## 0. Cách dùng tài liệu này

- Mỗi màn ghi rõ **milestone** làm nó. Chỉ dựng màn (hoặc phần màn) thuộc milestone đang làm.
- `docs/design/stitch/` là **tham chiếu**, không phải code để chép. Không copy `tailwind.config.js` hay HTML của Stitch vào app. Chỉ lấy màu, khoảng cách, bố cục, chữ hiển thị; viết lại bằng React + Tailwind + component trong `packages/ui`, token khai báo ở `packages/config`.
- Ảnh chụp trong mockup (ảnh bìa sự kiện, ảnh địa điểm) **không** đưa vào repo. Ảnh sự kiện lấy từ dữ liệu thật (MinIO); thiếu ảnh dùng `ImagePlaceholder`.
- `stitch/DESIGN.md` bổ sung giá trị chi tiết (line-height, letter-spacing, bóng đổ phụ `0 2px 8px rgba(0,0,0,0.04)`, bảng màu tối). Khi lệch với file này thì **theo file này**. Các chỗ lệch đã biết:
  - Nền trang và nền phụ: dùng `#FFFFFF` và `#F7F7F7` (bảng mục 1.1), không dùng `#FBF9F9` / `#F5F3F3` trong phần mô tả của DESIGN.md.
  - Chuyển động: chỉ đổi màu nút, hover thẻ và thanh tiến độ, 150ms `ease-out`. Cho phép ảnh thẻ sự kiện phóng `scale(1.03)` trong khung `overflow-hidden` khi rê chuột, tắt khi `prefers-reduced-motion`. Không thêm hiệu ứng khác.
  - Bảng màu `dark` của DESIGN.md chỉ dùng cho PWA check-in (M3.2), web không có chế độ tối.
- Tên sản phẩm luôn là **VéHub**. Không dùng tên, logo hay tài sản thương hiệu của Airbnb trong code, token hay giao diện.
- Chữ trong ngoặc vuông như `[Tên sự kiện]`, `[GIÁ]` là **dữ liệu thật lấy từ API**, không phải chữ cố định.
- Phần có nhãn `V2` / `V3` trên mockup: hiển thị đúng như mockup (nút bị tắt kèm nhãn), **không** làm chức năng.
- Không thêm màn, thêm khối hay đổi bố cục ngoài tài liệu này. Cần thay đổi → ghi vào "Câu hỏi mở".

## 1. Design tokens

Khai báo **một lần** trong `packages/config` (Tailwind preset) và dùng qua class, không viết mã màu rải rác trong component.

### 1.1 Màu (Airbnb-Inspired Palette)

| Token | Giá trị | Dùng cho |
|---|---|---|
| `background` / `surface` | `#FFFFFF` | Nền trang, thẻ, header, panel |
| `surface-container-low` | `#F7F7F7` | Nền phụ, footer, khung tìm kiếm, ô thống kê |
| `outline-variant` (`border`) | `#EBEBEB` | Viền thẻ, đường kẻ mảnh |
| `outline` (`border-strong`) | `#B0B0B0` | Viền input, nút phụ |
| `on-surface` (`ink`) | `#222222` | Chữ chính |
| `on-surface-variant` (`muted`) | `#6D6D6D` | Chữ phụ, nhãn (đạt >= 4.5:1 trên nền trắng và `#FFECEE`) |
| `primary` | `#BA0049` | Nút chính, viền được chọn, thanh tiến độ (tương phản AA với chữ trắng) |
| `primary-container` | `#E31C5F` | Trạng thái hover nút chính |
| `brand-coral` | `#FF385C` | Điểm nhấn thương hiệu / icon trang trí |
| `surface-variant` (`primary-soft`) | `#FFECEE` | Nền mục đang chọn |
| `success` / `success-container` | `#006D03` / `#DCFCE7` (chữ trên nền soft: `#14532D`) | Còn vé, hợp lệ, thanh toán xong |
| `warning` / `warning-container` | `#92400E` / `#FEF3C7` (chữ trên nền soft: `#78350F`) | Sắp hết, đếm ngược, sắp mở bán |
| `error` / `error-container` | `#BA1A1A` / `#FFDAD6` (chữ trên nền soft: `#93000A`) | Hết vé, từ chối, lỗi |
| `dark-background` (`admin-nav` / `checkin-bg`) | `#0B1020` | Menu bên tối của BTC và nền PWA check-in |

### 1.2 Chữ

- Font chính: **Be Vietnam Pro** (400, 500, 600, 700) qua `next/font/google` cho toàn bộ tiêu đề và nội dung; fallback `sans-serif`.
- Font đơn cách: **Source Code Pro** (500, 600) cho mã vé, mã đơn, đồng hồ đếm ngược.
- Cỡ chữ: `label-sm` (12) · `body-sm` / `label-md` (13) · `body-md` / `label-lg` (14) · `title-md` (15) · `title-lg` / `body-lg` (16) · `headline-sm` (18) · `headline-md` (22) · `headline-lg` (28, mobile 22) · `display-lg` (36, mobile 28).
- Số có định dạng `tabular-nums` cho đồng hồ đếm ngược, mã vé, bảng số liệu, giá tiền.
- Tiền: `1.250.000 đ` (dấu chấm phân nghìn, `đ` cuối). Ngày giờ: `Thứ Bảy, 20/12 · 19:30`.

### 1.3 Khoảng cách, bo góc, kích thước

- Lưới khoảng cách bội số 4: 4, 8, 12, 16, 24, 40.
- Bo góc: `8px` (sm) · `10px` (default) · `12px` (nút, input) · `16px` (thẻ ảnh sự kiện 4:3) · `24px` (khối nổi bật, thẻ tóm tắt đơn) · `9999px` (thanh tìm kiếm pill, chip lọc, badge).
- Nội dung trang: `max-width: 1280px` (`max-w-7xl`), padding ngang `16px` (mobile) / `24px`–`40px` (desktop).
- **Vùng bấm tối thiểu 44×44px** (nút, stepper, tab).
- Bóng đổ khuếch tán nhẹ (`0 6px 16px rgba(0,0,0,0.08)`) chỉ dùng cho thanh tìm kiếm pill và thẻ đặt vé sticky; không dùng glassmorphism (`backdrop-blur`) hay emoji. Icon: **Material Symbols Outlined**, **tự host** (gói npm ghim phiên bản, đóng gói cùng app), không tải từ CDN lúc chạy; icon trang trí có `aria-hidden="true"`.

## 2. Component dùng chung (`packages/ui`)

| Component | Mô tả | Biến thể / trạng thái |
|---|---|---|
| `Button` | Nút | `primary` (nền primary `#BA0049`, chữ trắng), `secondary` (viền border), `danger-outline`, `success`; `disabled` |
| `Badge` | Nhãn tròn | `success`, `warning`, `error` (`danger`), `status` / `numeric` |
| `Chip` | Lọc danh mục | `filter` (pill bo tròn, đang chọn nền `#222222` chữ trắng), `input`, `with-icon` |
| `Card` | Khung surface | `interactive` (thẻ ảnh 4:3 bo 16px), `elevated` (thẻ nổi bo 24px có bóng nhẹ) |
| `Field` | `label` + `input`/`select`/`textarea` | lỗi (viền error + dòng lỗi) |
| `QuantityStepper` | Nút − / số / + (44px tròn) | tắt khi hết vé hoặc chạm giới hạn |
| `Tabs` | `role="tablist"` | — |
| `Stat` | Ô chỉ số: nhãn, giá trị, ghi chú | — |
| `ProgressBar` | `role="progressbar"` có `aria-valuenow` | — |
| `CountdownBanner` | Dải vàng, `role="timer"` | sắp hết giờ (< 1 phút) đổi sang danger |
| `ImagePlaceholder` | Khung ảnh `surface-container-low` | dùng khi sự kiện chưa có ảnh |
| `SiteHeader` | Logo + thanh tìm kiếm pill + menu + dải danh mục icon | biến thể `minimal` (logo + thông tin suất, dùng ở Queue/Checkout) |
| `AppShell` | Menu bên + nội dung | `org` (menu tối), `admin` (menu sáng) |

Thông báo lỗi từ API (RFC 9457) hiển thị qua `lib/problem.ts` → chuỗi tiếng Việt theo `code`: `sold_out` "Hạng vé này đã hết", `hold_expired` "Đã hết thời gian giữ vé", `limit_exceeded` "Vượt quá số vé cho phép mỗi đơn", `queue_token_invalid` "Phiên chờ đã hết hạn, vui lòng vào lại hàng đợi".

## 3. Đặc tả từng màn

### 3.1 Trang chủ — `apps/web/src/app/(buyer)/page.tsx` · M0.5 (khung) + M1.3 (dữ liệu)

Ảnh `screens/01-trang-chu.png`

- **SiteHeader**: logo "VéHub" → `/`; thanh tìm kiếm dạng viên thuốc (pill) gồm ô từ khoá (placeholder "Tìm sự kiện, nghệ sĩ, địa điểm"), ô chọn thành phố ("Toàn quốc" = không lọc) và nút tìm kiếm tròn màu `primary` → `/search?q=...&city=...`; link "Vé của tôi", "Dành cho BTC", nút "Đăng nhập". Khi đã đăng nhập, nút "Đăng nhập" thay bằng chip avatar (chữ cái đầu + tên) mở menu "Vé của tôi", "Đăng xuất". Ngay bên dưới là dải danh mục có icon (`role="tablist"`): Tất cả, Nhạc sống, Sân khấu & kịch, Hội thảo, Thể thao, Khác.
- **Sự kiện nổi bật**: thẻ ngang bo 24px, ảnh bìa trái, phải gồm badge thời điểm mở bán, tên, địa điểm · thành phố · ngày, giá "Từ ...", nút "Xem chi tiết" và "Nhắc tôi · V3" (tắt).
- **Sự kiện sắp diễn ra**: tiêu đề + 3 bộ lọc pill (Thành phố, Thời gian, Giá) → query của `GET /events`. Lưới thẻ 4 cột (`grid-cols-1 sm:grid-cols-2 lg:grid-cols-4`); mỗi thẻ lấy ảnh làm trung tâm (`aspect-[4/3]`, bo 16px, badge trạng thái nổi góc trên trái), bên dưới là danh mục chữ hoa, tên sự kiện, ngày · giờ · thành phố, giá từ. Cả thẻ là link tới `/events/{slug}`.
- **Footer**: "VéHub — dự án học tập, không bán vé thật" + liên kết chính sách.
- Trạng thái: đang tải (skeleton thẻ), rỗng ("Chưa có sự kiện phù hợp"), lỗi API.
- **M0.5 chỉ làm**: SiteHeader, khung trang rỗng, footer, và ô trạng thái backend (`/healthz`). Phần sự kiện làm ở M1.3.

### 3.2 Chi tiết sự kiện — `(buyer)/events/[slug]/page.tsx` · M1.3 (hiển thị) + M2.6 (chọn vé)

Ảnh `screens/02-chi-tiet.png`

- Breadcrumb; danh mục, tên (h1), địa điểm, ban tổ chức; nút "Chia sẻ · V3" và "Lưu · V3" bị tắt; ảnh bìa toàn chiều rộng nội dung, bo 24px, cao 320px (mobile 200px).
- Bố cục 2 cột: nội dung (`flex: 999 1 560px`) + thẻ "Đơn của bạn" bên phải (`flex: 1 1 300px`, sticky). Ở màn hẹp, thẻ đơn xuống dưới.
- **Chọn suất diễn**: các nút suất (ngày + giờ); suất đang chọn viền primary 2px nền primary-soft.
- **Thông báo bắt buộc trước khi chọn vé** (SPEC E6): dải warning "Suất này mở bán lúc ... và có phòng chờ. Tối đa N vé mỗi đơn." — N lấy từ `max_per_order`.
- **Bảng hạng vé**: tên + mô tả, giá, trạng thái (Còn vé / Sắp hết / Hết vé), `QuantityStepper`. Sắp hết khi số vé còn lại lớn hơn 0 và không quá 10% tổng số vé hoặc không quá 5 vé. Hết vé → stepper tắt. Tổng số vé chạm giới hạn → nút + tắt.
- Thẻ "Đơn của bạn": bộ đếm "đã chọn / N vé" ở góc phải tiêu đề, các dòng hạng × số lượng, phí dịch vụ, tổng; nút "Mua vé" → nếu `queue_enabled` thì `/queue/{showtimeId}`, ngược lại gọi `POST /holds` rồi tới `/checkout/{holdId}`. Ghi chú "Vé được giữ 10 phút sau khi chọn".
- Khối Giới thiệu, Địa điểm (ô bản đồ), Chính sách vé.
- Số lượng còn vé đọc từ `GET /showtimes/{id}/availability`, làm mới mỗi 5 giây khi đang trong giờ mở bán.

### 3.3 Phòng chờ ảo — `(buyer)/queue/[showtimeId]/page.tsx` · M4.1

Ảnh `screens/03-phong-cho.png`

- `SiteHeader minimal`: logo + "[Tên sự kiện] · [suất]".
- Thẻ trung tâm (max-width 720px): badge "Phòng chờ", tiêu đề "Bạn đang trong hàng đợi", mô tả "Giữ trang này mở... Tải lại trang không làm mất chỗ".
- 3 ô `Stat`: Vị trí của bạn, Người phía trước, Chờ ước tính. `ProgressBar` + dòng "Cập nhật mỗi 3 giây".
- Vào hàng qua `POST /api/v1/showtimes/{showtimeId}/queue/join`, sau đó poll `GET /api/v1/queue/{queueId}` mỗi 3 giây. Khi nhận `queueToken` → lưu token, chuyển sang bước chọn vé (về trang chi tiết ở chế độ đã vào cửa, hoặc thẳng `POST /holds` nếu đã chọn sẵn).
- 2 thẻ thông tin: "Khi đến lượt" (10 phút để hoàn tất), "Giới hạn mua".
- Nút "Mô phỏng: đến lượt" trên mockup **chỉ có ở môi trường dev** (`NODE_ENV !== 'production'`).
- Lỗi `403 queue_token_invalid` ở bước sau → quay lại trang này (SPEC E7).

### 3.4 Giữ chỗ & thanh toán — `(buyer)/checkout/[holdId]/page.tsx` · M2.6

Ảnh `screens/04-thanh-toan.png`

- Header có thanh bước: 1. Chọn vé ✓ · 2. Thông tin & thanh toán (đang ở) · 3. Nhận vé.
- `CountdownBanner` toàn chiều ngang: "Vé của bạn đang được giữ..." + đồng hồ mm:ss tính từ `expiresAt` của hold. Về 0 → hiện thông báo `hold_expired`, nút "Chọn lại vé" về trang chi tiết (SPEC F2).
- Cột trái: thẻ "Thông tin người nhận vé" (Họ và tên, Số điện thoại, Email nhận vé) lấy từ tài khoản và **chỉ đọc** (giữ quyết định của M2.6); ô Số điện thoại chỉ hiện khi tài khoản có số điện thoại; thẻ "Phương thức thanh toán": "Cổng thanh toán thử nghiệm" (chọn sẵn) và "VNPay (sandbox) · Có ở V2" (tắt).
- Cột phải "Tóm tắt đơn": ảnh nhỏ + tên + suất + địa điểm, các dòng vé, phí, tổng; dòng chú thích mã giữ chỗ (font đơn cách) "Bấm Thanh toán nhiều lần cũng chỉ tạo một đơn"; nút "Thanh toán" (`POST /orders` kèm `Idempotency-Key` sinh một lần cho mỗi hold) → chuyển tới `paymentUrl`; nút "Huỷ giữ chỗ" (`DELETE /holds/{id}`) → về trang chi tiết.
- Nút "Thanh toán" tắt và hiện trạng thái đang xử lý sau lần bấm đầu (SPEC E5).
- Trang kết quả `orders/[id]/result`: poll `GET /orders/{id}` tới khi `paid` → chuyển `/me/tickets`; `expired`/lỗi → thông báo tương ứng.

### 3.5 Vé của tôi — `(buyer)/me/tickets/page.tsx` · M2.5

Ảnh `screens/05-ve-cua-toi.png`

- Banner success "Thanh toán thành công." — chỉ hiện khi quay về với query `?paid=1`. Trong lúc chờ vé, hiện "Đang phát hành vé…" và làm mới mỗi 2 giây, tối đa 30 giây.
- Tiêu đề + `Tabs`: Sắp diễn ra / Đã qua.
- Mỗi vé một thẻ ngang: trái (badge trạng thái: Hợp lệ / Đã dùng / Đã chuyển; tên sự kiện; lưới 2 cột: Suất diễn, Hạng vé, Địa điểm, Mã vé; nút "Tải vé (PDF)" và "Tặng vé · V3" bị tắt); phải (đường kẻ đứt, mã QR 160px từ `qr_payload`, chú thích "Đưa staff quét tại cổng").
- Tải vé (PDF) · V2, nút tắt trong MVP.
- QR render ở client từ payload JWS (thư viện QR, không gọi dịch vụ ngoài).

### 3.6 Dashboard BTC — `(organizer)/org/showtimes/[id]/stats/page.tsx` · M1.4 (khung + menu) + milestone dashboard (số liệu)

Ảnh `screens/06-btc-dashboard.png`

- `AppShell org`: menu tối bên trái — Sự kiện của tôi, Dashboard suất diễn, Hạng vé, Người mua, Staff check-in · V2 (tắt), Hồ sơ BTC. Màn hẹp: menu xếp lên trên.
- Đầu trang: tên sự kiện, trạng thái (Nháp / Chờ duyệt / Đã duyệt · Đang mở bán), chọn suất diễn, nút "+ Tạo sự kiện".
- 4 `Stat`: Doanh thu, Vé đã bán, Đang giữ chỗ, Còn lại.
- Bảng "Bán vé theo hạng": Hạng, Giá, Tổng, Đã bán, Đang giữ, Còn lại, Tiến độ (`ProgressBar` = (đã bán + đang giữ)/tổng). Badge warning khi đang mở bán: "không giảm số lượng dưới số đã bán + đang giữ, không đổi giá" (SPEC E10).
- Bảng "Người mua gần đây": Mã đơn, Người mua (**tên và email che bớt**), Vé, Tổng, Trạng thái; nút "Xuất CSV · V3" tắt.
- Bảng rộng nằm trong khung `overflow-x: auto`.

### 3.7 Admin — Duyệt — `(admin)/admin/events/page.tsx` · M1.5

Ảnh `screens/07-admin.png`

- `AppShell admin`: menu sáng — Duyệt ban tổ chức (badge số chờ), Duyệt sự kiện (badge), Người dùng · V2 (tắt), Audit log.
- Hai cột: danh sách chờ duyệt (mỗi dòng là `button`: tên, BTC, thời gian gửi; dòng đang chọn nền primary-soft) + panel chi tiết (ảnh bìa, tên, `dl` thông tin: Ban tổ chức, Suất diễn, Hạng vé, Phòng chờ; ô "Ghi chú (bắt buộc khi từ chối)"; nút "Duyệt và công khai" (success) và "Từ chối" (danger-outline)).
- Từ chối khi ghi chú rỗng → lỗi tại ô ghi chú. Dòng chú thích "Mọi lần duyệt hoặc từ chối được ghi vào audit log".
- Màn duyệt ban tổ chức (`/admin/organizers`) dùng cùng bố cục.

### 3.8 PWA check-in — `apps/checkin/src/app/scan/[showtimeId]/page.tsx` · M3.2

Ảnh `screens/08-checkin.png` (khung điện thoại 390×844)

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
- **Không** thêm hiệu ứng chuyển động ngoài những gì ghi ở mục 0 (đổi màu nút, hover thẻ, thanh tiến độ).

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
| Dashboard BTC có số liệu | `(organizer)/org/showtimes/[id]/stats` | M2.7 |
| **CR-002** — token, font, icon, component nền, công cụ chụp màn hình | `packages/config`, `packages/ui`, `e2e/visual` | M2.8 |
| **CR-002** — SiteHeader, footer, trang chủ, tìm kiếm | `(buyer)/layout.tsx`, `(buyer)/page.tsx`, `(buyer)/search` | M2.9 |
| **CR-002** — chi tiết sự kiện, checkout, trang kết quả, Vé của tôi | `events/[slug]`, `checkout/[holdId]`, `orders/[id]/result`, `me/tickets` | M2.10 |
| **CR-002** — khu BTC, Admin, đăng nhập | `(organizer)/...`, `(admin)/...`, `(auth)/login` | M2.11 |
| PWA check-in | `apps/checkin` | M3.2 (dựng thẳng theo bản CR-002) |
| Phòng chờ ảo | `(buyer)/queue/[showtimeId]` | M4.1 (dựng thẳng theo bản CR-002) |

## 6. Lịch sử thay đổi

- **CR-002 · 2026-12-08** — Đổi toàn bộ phong cách sang bộ thiết kế mới (lấy cảm hứng từ Airbnb): bảng màu primary `#BA0049`, thêm Source Code Pro và Material Symbols, header pill + dải danh mục icon, thẻ sự kiện ảnh 4:3. Thêm chọn thành phố trong header, chip avatar khi đã đăng nhập, nút Chia sẻ/Lưu (V3, tắt). Không đổi chức năng, API hay dữ liệu. Thay `docs/design/source/*.dc.html` bằng `docs/design/stitch/`.

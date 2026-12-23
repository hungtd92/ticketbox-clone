# IMPLEMENTATION PLAN — Ticketbox Clone

> Kế hoạch thực hiện và theo dõi tiến độ. **Agent cập nhật file này sau mỗi milestone.**
> Chức năng xem `SPEC.md`, kỹ thuật xem `ARCHITECTURE.md`, vị trí file xem `CODEBASE.md`, quy tắc xem `AGENTS.md`.

## Cách dùng file này

- Làm **đúng thứ tự**. Chỉ bắt đầu milestone sau khi milestone trước đạt mục "Kiểm tra".
- Mỗi lần chỉ làm **một milestone**. Kết thúc milestone: đánh dấu `[x]`, ghi một dòng vào "Nhật ký", commit.
- Trạng thái: `[ ]` chưa làm · `[~]` đang làm · `[x]` xong · `[!]` bị chặn (ghi lý do vào "Câu hỏi mở").
- Gặp điều không rõ hoặc cần vượt phạm vi: **dừng lại, ghi vào "Câu hỏi mở"**, không tự quyết.

---

## Phase 0 — Nền móng

### [x] M0.1 Khung repo và hạ tầng local
- [x] Tạo `infra/` theo `ARCHITECTURE.md` mục 3 và phân kỳ ở `CODEBASE.md` mục 7.
- [x] `infra/docker-compose.yml`: postgres, redis, mailpit (meilisearch, minio để sẵn nhưng có thể tắt).
- [x] `Taskfile.yml` với các task `infra:up`, `infra:down`, `infra:ps`, `dev`, `gen`, `lint`, `test:unit`, `test:integration`, `test`, `seed`, `load` (xem `AGENTS.md` mục 1).
- [x] `.env.example`, `.gitignore`, `README.md` ngắn.
- **Kiểm tra:** `task infra:up` (xin duyệt chạy ngoài sandbox, hoặc người dùng tự chạy) → `task infra:ps` cho thấy các container healthy.

### [x] M0.2 Backend skeleton (Gradle multi-project)
- [x] `backend/settings.gradle.kts` với các subproject `app`, `platform`, `contracts`, `modules:queue`, `modules:inventory`, `modules:checkin`, `core`, `mock-payment`, `architecture-tests` (đúng cấu trúc trong `CODEBASE.md`).
- [x] Spring Boot 3 + Java 21, bật virtual threads, Actuator.
- [x] `platform`: cấu hình Redis, xử lý lỗi RFC 9457 (`@RestControllerAdvice`), logging JSON.
- [x] Flyway chạy migration theo từng schema (`app`, `queue`, `inventory`, `checkin`).
- [x] Gradle: source set `integrationTest` cho test dùng Testcontainers (hậu tố `IT`), tách khỏi unit test; nối vào `task test:unit` và `task test:integration`.
- **Kiểm tra:** `task dev` → `GET /actuator/health` trả `UP`.

### [x] M0.2b Công cụ cho sandbox
- [x] Cache trong repo: GRADLE_USER_HOME=.cache/gradle, .npmrc với store-dir=.cache/pnpm; khai báo trong env: của Taskfile.yml và .env.example; thêm .cache/ vào .gitignore.
- [x] task deps: tải trước dependency Gradle và pnpm install.
- [x] Tách task lint:fe, task test:fe (chạy trong sandbox); task lint và task test:unit gọi lại chúng.
- [x] task smoke: gọi GET /actuator/health, trả mã lỗi khác 0 nếu thất bại.
- [x] task progress: chạy scripts/dev/progress.sh.
- **Kiểm tra:** trong sandbox chạy được task progress, task lint:fe, task test:fe; qua bước xin duyệt, task deps rồi task lint và task test:unit pass và dùng cache trong .cache/.

### [x] M0.3 Contract và code generation
- [x] `api/openapi.yaml` khung (chỉ `/healthz` và schema `Problem`).
- [x] `proto/ticketbox/{queue,inventory,checkin}/v1/*.proto` khung + `buf.yaml`.
- [x] `task gen`: sinh interface Spring vào `backend/contracts`, sinh TS client vào `packages/api-client`.
- **Kiểm tra:** `task gen` chạy lại không tạo diff; `buf lint` pass.

### [x] M0.4 Kiểm tra kiến trúc và CI
- [x] Test `ApplicationModules.of(App.class).verify()`.
- [x] ArchUnit: cấm import `..internal..` của core nóng từ ngoài; cấm JPA trong `modules/*`.
- [x] GitHub Actions: `gradle test`, `buf lint`, `buf breaking`, kiểm tra code sinh không lệch, lint FE.
- **Kiểm tra:** CI xanh trên PR đầu tiên.

### [x] M0.5 Web skeleton
- [x] Backend implement GET /healthz theo openapi (bổ sung còn thiếu từ M0.3).
- [x] `apps/web`: Next.js App Router, Tailwind, shadcn/ui, TanStack Query, dùng `packages/api-client`.
- [x] Layout cơ bản: header, trang chủ rỗng, trang đăng nhập rỗng.
- **Kiểm tra:** `pnpm --filter web dev` chạy, trang chủ gọi được `/healthz`.

### [x] M0.5b Nền tảng UI theo UI_SPEC
- [x] Design tokens trong `packages/config`.
- [x] Button, Badge, Card, Field trong `packages/ui`.
- [x] SiteHeader, footer, khung trang chủ và ô trạng thái `/healthz` theo UI_SPEC mục 1–2 và 3.1.
- **Kiểm tra:** `task lint:fe`, `task test:fe` pass, không có mã màu hex trong `apps/web`, so khớp header và footer với `docs/design/screens/01-trang-chu.png`.
- **Kết quả:** Đã đối chiếu bố cục với `01-trang-chu.png` và chỉnh lề chung, hàng tìm kiếm, danh mục và footer. Font Be Vietnam Pro theo UI_SPEC. `task lint:fe` và `task test:fe` pass, không có mã màu hex trong `apps/web`.

### [x] M0.6 Cơ chế seed dữ liệu dev
- [x] Flyway repeatable migration `R__seed_<schema>.sql` đặt trong module sở hữu schema (core → `app`, `modules/inventory` → `inventory`, ...), ở location riêng `db/seed/<schema>`; chỉ nạp khi bật profile `dev` (khai báo trong `application-dev.yml`), không chạy ở prod và test.
- [x] Idempotent: UUID cố định + `INSERT ... ON CONFLICT DO NOTHING`. Không module nào seed schema của module khác (`AGENTS.md` mục 2, quy tắc 8).
- [x] `task seed`: chạy Flyway migrate với profile `dev`.
- [x] Chưa tạo bảng nghiệp vụ ở milestone này. Dữ liệu mẫu được thêm dần ở M1.1, M1.4, M2.1a, M3.1 khi bảng tương ứng ra đời.
- **Kiểm tra:** `task seed` chạy hai lần liên tiếp đều không lỗi; `task test:integration` xác nhận profile test không nạp seed.

---

## Phase 1 — Catalog + Auth

### [x] M1.1 Auth OTP + JWT
- [x] `/auth/otp/request`, `/auth/otp/verify` (OTP 6 số, 5 phút, tối đa 5 lần thử, lưu Redis).
- [x] Cấp access JWT 15 phút + refresh 7 ngày; `/.well-known/jwks.json`.
- [x] Email OTP gửi qua Mailpit.
- [x] Seed dev: 1 admin, 1 buyer (`R__seed_app.sql`).
- **Kiểm tra:** đăng nhập bằng email trên web, xem OTP trong Mailpit; test sai OTP 5 lần → bị khoá.

### [x] M1.4 Organizer tạo sự kiện
- [x] Đăng ký Organizer (`pending`); CRUD sự kiện, suất diễn (bảng organizers, organizer_members, venues, events, showtimes trong schema app); upload ảnh lên MinIO.
- [x] RBAC theo `organizer_members`.
- [x] Seed dev: 1 organizer đã duyệt, 3 sự kiện, mỗi sự kiện 1–2 suất diễn (`R__seed_app.sql`).
- **Kiểm tra:** organizer A không sửa được sự kiện của organizer B (test).

### [x] M1.3 Catalog đọc
- [x] `GET /events`, `GET /events/{slug}`; trang chủ theo danh mục; trang chi tiết dùng ISR.
- [x] Trang chi tiết hiện sự kiện và suất diễn; khối hạng vé hiển thị trạng thái chờ, nối dữ liệu ở M2.1b.
- **Kiểm tra:** 3 sự kiện seed hiển thị đúng; trang chi tiết không query DB ở mỗi request (kiểm qua log).

### [x] M1.5 Admin duyệt
- [x] Duyệt organizer và sự kiện; audit log.
- **Kiểm tra:** sự kiện chỉ hiện trên trang chủ sau khi duyệt (SPEC AC3).

### [x] M1.6 Tìm kiếm
- [x] Đồng bộ sự kiện `published` qua domain event, tạo lại chỉ mục trong dev và qua endpoint admin có audit.
- [x] Trang tìm kiếm có bộ lọc danh mục, thành phố, thời gian, phân trang và trạng thái tải, rỗng, lỗi. Bộ lọc Giá hiển thị ở trạng thái tắt đến M2.1b.
- **Kiểm tra:** tìm "nhac" ra sự kiện "Nhạc..." (không dấu vẫn ra).

---

## Phase 2 — Luồng mua vé General Admission

### [x] M2.1a Inventory core: giữ chỗ
- [x] `inventory.proto`: `Hold`, `Release`, `Confirm`, `GetAvailability`.
- [x] `InventoryPort` + adapter in-process; `scripts/redis/hold.lua`, `release.lua`.
- [x] jOOQ guard (ARCHITECTURE mục 6.3); `SoldOutException`; idempotent theo `requestId`.
- [x] Thêm NoCrossSchemaAccessTest khi có jOOQ codegen.
- [x] `POST /holds`, `DELETE /holds/{id}`, `GET /showtimes/{id}/availability` (đọc Redis).
- [x] Seed dev: tổng 5 hạng vé cho các suất đã seed (`R__seed_inventory.sql`, dùng đúng UUID suất diễn của M1.4).
- **Kiểm tra:** test Testcontainers **500 virtual thread tranh 50 vé → đúng 50 hold** (SPEC AC6), không oversell (AC7); test E1, E2, E5, E6.

### [x] M2.1b Hạng vé trong sản phẩm
- [x] BTC liệt kê, thêm, sửa và xoá hạng vé theo quyền sở hữu và trạng thái sự kiện qua InventoryPort.
- [x] Khoá E10, guard số vé đã bán và đang giữ, đồng bộ Redis sau commit.
- [x] Chỉ mở quyền giữ chỗ khi Admin duyệt. RPC đặt quyền có thể gọi lại an toàn.
- [x] Trang chủ và tìm kiếm hiện giá, bộ lọc giá và trạng thái Hết vé.
- [x] Trang chi tiết hiện bảng hạng vé và làm mới tồn kho trong giờ bán. Panel Admin hiện số hạng và tổng vé.

### [x] M2.2 Hết hạn hold
- [x] JobRunr job `releaseExpiredHold` hẹn đúng `expiresAt`, có job quét dự phòng mỗi 15 giây.
- [x] Job đối soát Redis từ DB mỗi phút, gồm cả thay đổi tổng vé chưa đồng bộ được sau commit.
- **Kiểm tra:** SPEC AC2 (vé quay lại kho ≤ 30 giây), AC7 (200 luồng không oversell) và E2 (khoá Redis thiếu hoặc lệch).

### [x] M2.3 Ordering
- [x] `POST /orders` từ hold, `GET /orders/{id}`; state machine order; `Idempotency-Key`.
- **Kiểm tra:** test chuyển trạng thái hợp lệ/không hợp lệ; test E5.

### [x] M2.4 Mock payment + webhook
- [x] `mock-payment`: trang thanh toán giả (thành công / thất bại), gửi webhook có chữ ký HMAC.
- [x] `POST /payments/mock/webhook`: kiểm chữ ký, idempotent theo `provider_txn_id`, publish `PaymentSucceeded` hoặc `PaymentFailed`.
- [x] Ordering: `OrderPaid` → `InventoryPort.confirm` → `OrderConfirmed`.
- **Kiểm tra:** SPEC AC9 (webhook gửi 3 lần); test E3, E4.

### [x] M2.5 Phát hành vé + email
- [x] Listener Ticketing nhận `OrderConfirmed`: sinh `tickets`, QR JWS ký Ed25519; email có QR.
- [x] Trang "Vé của tôi".
- **Kiểm tra:** SPEC AC1 qua API, trang thanh toán giả, Mailpit và trang Vé của tôi. SPEC AC8 qua luồng mua song song trên DB test sạch.

### [x] M2.6 UI luồng mua
- [x] Chọn hạng vé, hiển thị giới hạn mỗi đơn, đồng hồ đếm ngược, trang kết quả poll đơn hàng.
- **Kiểm tra:** Playwright E2E cho F1 và F2.

### [x] M2.7 Dashboard BTC có số liệu
- [x] Hiển thị số liệu theo suất diễn theo UI_SPEC mục 3.6: doanh thu, vé đã bán, đang giữ chỗ và còn lại.
- [x] Bảng bán vé theo hạng và tiến độ, cảnh báo giới hạn chỉnh sửa khi đang mở bán, bảng người mua gần đây với tên và email che bớt.
- **Kiểm tra:** số liệu khớp suất đã chọn, tiến độ tính theo (đã bán + đang giữ)/tổng, bảng rộng cuộn ngang và thông tin người mua được che.

---

## Phase 2b — Làm mới giao diện (CR-002)

> Áp dụng bộ thiết kế mới theo `docs/design/UI_SPEC.md` (bản CR-002) và ảnh `docs/design/screens/01–08`.
> **Chỉ đổi giao diện**: không đổi API, contract OpenAPI/proto, DB, luồng nghiệp vụ hay quyền. Cần đổi những thứ đó → dừng, ghi "Câu hỏi mở".
> Màn chưa làm dựng thẳng theo bản mới ở milestone của nó: Phòng chờ (03) ở M4.1, PWA check-in (08) ở M3.2.
> Mỗi milestone: giữ nguyên tên truy cập (role, label, text nút) mà Playwright F1/F2 đang dùng; nếu buộc phải đổi thì sửa test trong cùng milestone. `task e2e` phải pass.

### [x] M2.8 Token, font, icon, component nền và công cụ chụp màn hình
- [x] `packages/config`: thay bảng màu, chữ, bo góc, bóng đổ theo UI_SPEC mục 1. Giữ tên token ngữ nghĩa (`primary`, `ink`, `muted`, `border`…) để các màn cũ tự đổi màu, không còn token của bảng cũ.
- [x] Font Be Vietnam Pro + Source Code Pro qua `next/font/google`; Material Symbols Outlined tự host (gói npm ghim phiên bản), không tải CDN lúc chạy.
- [x] `packages/ui`: cập nhật Button, Badge, Card, Field; thêm hoặc cập nhật Chip, QuantityStepper, Tabs, Stat, ProgressBar, CountdownBanner, ImagePlaceholder theo UI_SPEC mục 2. Vitest cho biến thể, trạng thái tắt và thuộc tính a11y.
- [x] Công cụ chụp màn hình `e2e/visual/` (Playwright, chỉ chụp, không so ảnh): đăng nhập bằng tài khoản seed, chụp các route đã có ở 1280px và 375px vào `test-results/screens/<route>-<width>.png`; `task e2e:screens`.
- **Kiểm tra:** `task lint:fe`, `task test:fe` pass; không có mã hex ngoài `packages/config`; `task e2e` (F1, F2) pass; `task e2e:screens` ra ảnh cho mọi route hiện có.

### [x] M2.9 Khung buyer, trang chủ và tìm kiếm
- [x] SiteHeader theo UI_SPEC 3.1: thanh tìm kiếm pill (từ khoá + chọn thành phố → `/search?q=&city=`), dải danh mục có icon, chip avatar và menu khi đã đăng nhập, biến thể `minimal`. Footer mới.
- [x] Trang chủ: khối sự kiện nổi bật và lưới thẻ ảnh 4:3 (4/2/1 cột), badge trạng thái, bộ lọc pill. Dữ liệu từ API hiện có, không thêm endpoint.
- [x] Trang tìm kiếm dùng cùng thẻ sự kiện và bộ lọc. Đủ trạng thái đang tải (skeleton), rỗng, lỗi.
- **Kiểm tra:** so khớp `01-trang-chu.png` qua ảnh `task e2e:screens` ở 1280px và 375px; tìm "nhac" vẫn ra sự kiện Nhạc (M1.6); `task e2e` pass.

### [x] M2.10 Chi tiết sự kiện, thanh toán, kết quả và Vé của tôi
- [x] Chi tiết (UI_SPEC 3.2): ảnh bìa bo 24px, nút suất diễn, dải E6, bảng hạng vé, thẻ "Đơn của bạn" sticky có bộ đếm "đã chọn / N vé"; "Chia sẻ · V3", "Lưu · V3" tắt.
- [x] Checkout (3.4): header minimal + thanh 3 bước, CountdownBanner toàn chiều ngang (mm:ss font đơn cách), thông tin người nhận chỉ đọc, phương thức thanh toán, tóm tắt đơn có mã giữ chỗ.
- [x] Trang kết quả đơn cùng phong cách. Vé của tôi (3.5): thẻ vé ngang, cột QR nền phụ, đường kẻ đứt, Tabs.
- **Kiểm tra:** so khớp `02-chi-tiet.png`, `04-thanh-toan.png`, `05-ve-cua-toi.png` ở 1280px và 375px; `task e2e` (F1, F2, E5 bấm đúp) pass.

### [x] M2.11 Khu BTC, Admin, đăng nhập và rà soát
- [x] AppShell `org` (menu tối có icon) và `admin` (menu sáng, badge số chờ duyệt lấy từ API danh sách chờ hiện có).
- [x] Dashboard suất diễn (3.6) và Admin duyệt sự kiện, duyệt BTC (3.7) theo ảnh. Các trang không có mockup (danh sách và form sự kiện, hạng vé, audit log, đăng nhập OTP) chỉ đổi sang token và component mới, giữ bố cục.
- [x] Rà soát toàn bộ `apps/web`: không còn class, màu hay component kiểu cũ; mọi trang chạy ở 375px.
- **Kiểm tra:** so khớp `06-btc-dashboard.png`, `07-admin.png`; `task test:integration` không đổi; `task e2e` pass; bộ ảnh `task e2e:screens` đầy đủ, người dùng duyệt trước khi đóng Phase 2b.

---

## Phase 3 — Check-in

### [x] M3.1 Check-in core
- [x] `checkin.proto`, `CheckinPort`; `GET /checkin/showtimes/{id}/manifest`, `POST /checkin/scans` (lượt sớm nhất thắng).
- [x] Seed dev: 1 staff thuộc organizer đã seed.
- **Kiểm tra:** `E8_twoDevicesSameTicket_earliestWinsIT` và `E9_tamperedQr_rejectedIT` trên server.

### [x] M3.2 PWA check-in
- [x] `apps/checkin`: đăng nhập staff, tải manifest + public key vào IndexedDB, quét camera, xác thực chữ ký offline, hàng đợi đồng bộ.
- [x] Giao diện tối theo UI_SPEC 3.8 bản CR-002 và ảnh `08-checkin.png`, dùng chung token trong `packages/config`.
- **Kiểm tra:** SPEC AC4 (tắt mạng vẫn quét, < 300 ms); test E9 (QR sửa → không hợp lệ).

---

## Phase 4 — Chịu tải

### [x] M4.1 Queue core
- [x] `queue.proto`, `QueuePort`; `POST /showtimes/{showtimeId}/queue/join`, `GET /queue/{queueId}`; `queue_admit.lua`; scheduler cấp `queueToken`.
- [x] Inventory từ chối khi thiếu/sai token (E7).
- [x] UI phòng chờ theo UI_SPEC 3.3 bản CR-002 và ảnh `03-phong-cho.png`.
- **Kiểm tra:** test E7; demo 1.000 người dùng ảo vào hàng đợi.

### [x] M4.2 Chống bot + rate limit
- [x] Turnstile ở `queue/join` và OTP; Bucket4j theo IP/user.
- **Kiểm tra:** test E12 (vượt ngưỡng → 429).

### [x] M4.3 Observability
- [x] OpenTelemetry Java agent; Prometheus, Loki, Tempo, Grafana trong compose; dashboard: RPS, độ dài hàng đợi, tồn kho còn lại, lỗi theo endpoint.
- **Kiểm tra:** SPEC AC13.

### [x] M4.4 Load test
- [x] `infra/k6` có spike, booking (20% bỏ ngang), webhook storm, chaos restart và chaos flush.
- [x] Lưu kết quả đã đo và hướng dẫn bàn giao trong [baseline tải](docs/loadtest/baseline.md).
- **Phạm vi đóng** gồm bốn kịch bản spike, booking, webhook và chaos restart cùng biến thể chaos flush đã chạy smoke, `load:verify` PASS. Spike laptop nhiều IP và một IP PASS AC10 trên SHA đo cuối `816b5d60c803542036fbd8b2eba6a6a7c0591ad8`. Công cụ `load:*`, Redis diagnostics và snapshot Prometheus hoàn chỉnh tại SHA `ba7d17b228529275e93e538c28089fec159a420d`. PM-007, PM-008 và PM-009 đã sửa. PM-010 ở trạng thái **Chấp nhận (theo dõi)**.

### [!] M4.5 Baseline tải đầy đủ (laptop + full)
- **Hoãn (2026-12-15):** chạy ở D9 trên AWS với k6 trên EC2 riêng (tránh k6 dùng chung CPU với backend như PM-010). Vẫn bắt buộc xong trước Phase 6.
- **Theo dõi PM-010:** nếu có lại 503 cùng Redis server latency ≥ 100 ms, hoặc 503 khi CPU máy chưa bão hoà, giữ bằng chứng và mở lại PM-010.

---

## Phase D — Triển khai VPS + AWS

> Thiết kế: `docs/deployment/` và ADR-012. Môi trường: dev (máy cá nhân), stg (VPS, luôn bật), prod (AWS, bật khi học).
> Không commit thông tin bí mật (khoá AWS, IP/SSH key VPS, email Budgets): dùng `terraform.tfvars` (đã ignore), biến môi trường, OIDC.

### [x] D1 Tài khoản AWS và Terraform bootstrap
- [ ] Hướng dẫn thao tác tay (người dùng làm): MFA root, IAM Identity Center + user quản trị, `aws configure sso`, rà Cost Explorer tắt tài nguyên cũ, bật cost allocation tag `project`.
- [ ] `infra/terraform/bootstrap/`: bucket state (versioning, mã hoá, chặn public, khoá state), OIDC provider GitHub, role `gha-ecr-push` / `gha-tf-plan` / `gha-tf-apply` (trust đúng repo/nhánh/environment), Budgets 5/10/15 USD + forecast 15 USD, CloudTrail, 4 repo ECR (scan on push, lifecycle).
- [ ] `terraform import` hosted zone `lab.lukeiscoder.com` (đã tạo tay), không tạo zone mới; output 4 nameserver để đối chiếu.
- **Kiểm tra:** `terraform plan` sau apply không còn thay đổi; `dig NS lab.lukeiscoder.com` khớp output; role OIDC assume được từ một workflow thử; Budgets gửi được email thử.

### [x] D2 Container và pipeline image
- [x] Dockerfile cho backend, mock-payment, web, checkin (multi-stage, user không root, multi-arch amd64/arm64).
- [x] `.github/workflows/images.yml`: build, Trivy (chặn CRITICAL), push ECR tag `sha-<7>` qua OIDC.
- **Kiểm tra:** 4 image trên ECR, chạy được bằng `docker run` cục bộ với `.env` dev; CI không dùng access key tĩnh.

### [~] D3 Staging trên VPS (k3s + Argo CD)
- [x] D3a · `infra/terraform/staging/` và [runbook](docs/deployment/D3-RUNBOOK.md). `infra/vps/`: script hardening (SSH key, ufw, unattended-upgrades, fail2ban, swap), cài k3s, cert-manager (DNS-01 Route 53, wildcard `*.lab.lukeiscoder.com`), Argo CD tối giản, CronJob làm mới token ECR.
- [x] D3b · Phần repo gồm hai Helm chart, SOPS + age, KSOPS, Application đọc `gitops/staging`, `task gitops:sync-staging`, Flyway PreSync, ảnh qua MinIO và [runbook](docs/deployment/D3-RUNBOOK.md#7-d3b).
- [x] D3b · Chủ hạ tầng sinh bản mã, đồng bộ và push nhánh staging, bootstrap Argo CD rồi xác minh F1 và ảnh trên VPS.
- [x] Chủ VPS xác nhận XFF từ hai mạng và chặn giả mạo.
- [ ] Kiểm tra lại IP rate limit sau ingress khi pod đổi IP. Giữ `forward-headers-strategy: none`, cấu hình `TICKETBOX_RATELIMIT_TRUSTED_PROXIES` theo CIDR pod thực tế (resolver hỗ trợ IP và CIDR). Ingress phải chuẩn hoá X-Forwarded-For, bảo vệ đường tới backend, kiểm thử hai client khác IP và header giả, kể cả khi pod đổi IP. Ánh xạ riêng `/api/healthz` sang `/healthz`.
- [~] D3c · [Báo cáo](docs/deployment/D3-REPORT.md) · Chờ CI và xác nhận trên VPS. CI gọi task đồng bộ `gitops/staging` khi main đổi deploy và sau khi Images push; `.github/workflows/smoke.yml`.
- **Kiểm tra:** merge `main` → stg tự cập nhật; `https://vehub-stg.lab.lukeiscoder.com` mua được vé (F1); blog `lukeiscoder.com` không đổi.

### [ ] D4 Mạng AWS
- [ ] `infra/terraform/network/`: VPC 2 AZ, subnet public/private-app/private-data, NAT instance `t4g.nano` (biến bật NAT Gateway khi demo), endpoint S3 gateway, Flow Logs. `terraform.yml`, `lab-destroy.yml` (lịch mỗi đêm).
- **Kiểm tra:** plan/apply/destroy sạch; chi phí theo giờ của từng cấu hình (lab nhẹ, lab EKS, demo HA) ghi vào ROADMAP; tổng tháng nằm trong 15 USD.

### [ ] D5 Dữ liệu AWS
- [ ] `infra/terraform/data/`: RDS Single-AZ (biến bật Multi-AZ khi demo), ElastiCache tuỳ chọn (biến bật khi demo), S3 + CloudFront OAC, SES, SSM Parameter Store.
- **Kiểm tra:** IT chạy được với ElastiCache (Lua tương thích); backup/PITR RDS bật.

### [ ] D6 ECS/EKS và prod
- [ ] `infra/terraform/ecs/` (đường chính, rẻ), `eks/` (bật theo buổi), `edge/`: EKS 2 AZ (Spot, Graviton), add-on, IRSA/Pod Identity, ALB, ACM, Route 53 `vehub.lab…`, WAF; Argo CD prod; `deploy/envs/prod`; `promote.yml`.
- **Kiểm tra:** promote cùng digest từ stg lên prod; rollback bằng `git revert`; destroy xong không còn tài nguyên tính giờ.

### [ ] D7 Hybrid và DR
- [ ] Site-to-Site VPN VPS ↔ VPC; DMS Postgres VPS → RDS; Route 53 failover; đo RPO/RTO.

### [ ] D8 Event-driven
- [ ] SNS/SQS + DLQ cho phát vé/email (M5.6, `@Externalized`); Lambda thumbnail.

### [ ] D9 Vận hành
- [ ] Container Insights, GuardDuty, Config; chạy M4.5 trên AWS với k6 trên EC2 riêng.

---

## CR-004 sau Phase D · Nâng Spring Boot 4 trước demo production

- [ ] Nâng Spring Boot 4 và Spring Framework 7 lên bản OSS còn hỗ trợ. Framework 6.2 đã hết bản vá OSS cho hai CVE của PM-012. Xóa ngoại lệ Trivy trước 2027-02-28 hoặc tạm dừng phát hành nếu chưa hoàn tất.
- [ ] Xoá hai override PM-012 cho backend và mock-payment trong `backend/gradle/libs.versions.toml` và `backend/build.gradle.kts` khi nâng Boot 4. Bỏ Netty BOM `4.1.142.Final` và constraints Tomcat embedded `10.1.63` (core, el, websocket). Xác nhận BOM của Boot quản lý các phiên bản đã vá và quét lại hai image.
- [ ] Kiểm tra Jackson 3 (JSON, DTO, chữ ký webhook), Modulith (biên module và event registry), jOOQ (codegen, dialect, transaction) và JobRunr (starter, schema, job đã lưu). Chạy lại contract, concurrency IT, F1–F4 và scan đủ bốn image.

---

## Phase 5 — V2/V3 (sau khi hoàn thành Phase 0–4 đến M4.4)

- [ ] M5.1 Seatmap + SSE (khoá ghế Redis `NX EX`, optimistic lock DB)
- [ ] M5.2 Voucher
- [ ] M5.3 VNPay sandbox
- [ ] M5.4 Dashboard realtime cho organizer
- [ ] M5.5 Quản lý staff, hoàn tiền thủ công
- [ ] M5.6 Kafka/Redpanda qua `@Externalized`
- [ ] M5.7 Tặng vé (V3)
- [ ] M5.8 Resale (V3)
- [ ] M5.9 Google OAuth (V2)

---

## Phase 6 — Tách core nóng sang Go

Điều kiện bắt đầu là hoàn tất M4.5.

Thứ tự: Queue → Inventory → Check-in. Mỗi core lặp lại các bước:

- [ ] M6.1 `services/queue-go`: Gin (HTTP) + grpc-go (implement `queue.proto`) + go-redis (nạp cùng file Lua); verify JWT bằng JWKS.
- [ ] M6.2 Adapter gRPC client trong Spring; cấu hình `ticketbox.queue.mode=grpc`.
- [ ] M6.3 Chạy song song với sự kiện nhỏ; so với `docs/loadtest/baseline.md`.
- [ ] M6.4 Lặp lại cho `inventory-go` (sqlc, chép SQL guard từ jOOQ) và `checkin-go`.
- **Kiểm tra:** SPEC AC16 (test concurrency của Inventory pass qua adapter gRPC).

---

## Câu hỏi mở

- D3c · Máy chưa có actionlint. Chờ kết quả job actionlint trong Deploy lint hoặc đường dẫn binary có sẵn.

_(Agent ghi vào đây khi gặp điểm không rõ hoặc cần vượt phạm vi. Mỗi dòng: ngày · milestone · câu hỏi.)_


## Nhật ký

- 2026-12-23 · D3c [~] · [PM-018](docs/postmortems/PM-018-actionlint.md) · task actionlint v1.7.12 có SHA-256 và ShellCheck pass local, deploy:lint 144/144 pass, bốn check inspect giữ nguyên. Chờ CI Linux và xác nhận staging.

- 2026-12-23 · D3c [~] · Native Node, GitOps, smoke chỉ đọc, Argo 60s, XFF SSR. Lint FE, Buf, task lint, test:unit (105 Vitest), deploy:lint 144/144, tf:fmt, tf:validate, gen sạch, ShellCheck, fixture smoke và retry pass. Chờ actionlint trên CI, merge thật và xác nhận staging. Không chạy nhóm C.

- 2026-12-23 · D3b · Staging chạy trên k3s qua Argo CD (gitops/staging); F1 OK (mua vé, email QR qua Mailpit); XFF OK (2 mạng, giả mạo bị chặn); PM-017 MinIO → Chainguard

- 2026-12-22 · D3b [~] · [PM-017 · MinIO](docs/postmortems/PM-017-minio-images.md) · Chuyển staging từ Quay sang Chainguard, cập nhật Compose và ghim cùng OCI index amd64/arm64. B2 đã duyệt task deps để đọc metadata registry và task test:integration. Lint FE, Buf, lint, test:unit (81 Java, 104 Vitest), 102 IT gồm 10 OrganizerIT, Helm lint/template và deploy:lint kubeconform 1.37 (144/144) pass. Đã thử policy hai lần, GET/HEAD ảnh thành công, đọc ngoài prefix, list, ghi, xoá anonymous đều bị từ chối. Chờ chủ VPS đồng bộ gitops/staging không TAG và xác minh PVC, minio-0, bucket-init cùng ảnh qua ingress.

- 2026-12-22 · D3b · Xác nhận gitops/staging là orphan cùng repo. Kiểm tra lịch sử local và origin đã fetch, giới hạn ba cây deploy trước commit. Test chặn tổ tiên chung và file ngoài phạm vi, ShellCheck và deploy:lint 144/144 pass. Chưa tạo nhánh hay commit.

- 2026-12-22 · D3b · Đóng câu hỏi multi-source theo [ADR-014](docs/adr/ADR-014-staging-branch.md). Ba Application dùng một revision. ShellCheck và test rsync trên thư mục tạm pass, kiểm tra giữ/đổi tag, xoá file đúng phạm vi và chặn plaintext. Đã kiểm tra dữ liệu mẫu SOPS bằng recipient staging. Helm lint/template hai chart theo đường dẫn Argo, kubeconform 1.37 và deploy:lint 144/144 pass. tf:fmt, tf:validate pass, gen không tạo diff. Code app giữ nguyên sau lint, 81 unit Java, 104 Vitest và 101 IT đã pass. Không chạy task tạo secret, tạo commit, push hay lệnh nhóm C. D3 giữ [~] chờ chủ VPS kiểm tra sync, F1, IP và D3c.

- 2026-12-22 · D3b [~] · Lint FE, 104 Vitest, Buf, lint, 81 unit Java, 101 IT (B2 đã duyệt), deps (B2 đã duyệt) và deploy:lint 144/144 pass. Đã thử mã hoá dữ liệu mẫu bằng public key. Chưa chạy stg:secrets:init hay lệnh nhóm C. Dừng do giới hạn multi-source của Argo CD 3.6.7. Chưa apply, còn chờ hoàn thiện GitOps, tài liệu, kiểm tra cuối và F1.

- 2026-12-22 · D3b [~] · Đã chốt lưu key trong DB, dựng URL khi đọc, Traefik chuyển GET/HEAD cùng host đến MinIO, không thêm DNS.

- 2026-12-22 · D3b [~] · Đã đối chiếu CoverStorage, EventService và các màn dùng coverUrl. Chờ quyết định về đường đọc ảnh trước khi triển khai chart và kiểm tra D3b.
- 2026-12-22 · D3a · [PM-016](docs/postmortems/PM-016-images-required-checks.md) · Bỏ paths ở pull_request của Images, giữ bốn lượt inspect và lọc từng step. YAML, ShellCheck, 18 ca diff Git và đối chiếu matrix pass. Máy thiếu actionlint, chờ xác nhận check trên GitHub.
- 2026-12-22 · D3a · [PM-015](docs/postmortems/PM-015-contracts-platform-deps.md) · Tách deps:platform khỏi Contracts, ghim manifest và cache riêng cho Deploy lint. Đã duyệt deps và deps:platform. Local macOS arm64 pass task deps, lint, test:fe và deploy:lint (105/105). Chờ CI xác nhận trên Linux.
- 2026-12-21 · D3a · VPS hardening, k3s OIDC issuer, cert-manager wildcard LE production, Argo CD, ECR refresher
- 2026-12-21 · D3a [~] · Giới hạn TXT _acme-challenge.* cho mọi record trong batch DNS-01. Ghim k3s 1.37.4+k3s1, cert-manager 1.22.0, Helm 4.3.3, Argo CD chart 10.20.12 và app 3.6.7. ADR-013 ghi ngoại lệ image, runbook apply file plan. B2 deps đã duyệt. tf:fmt, tf:validate, deploy:lint (ShellCheck, render và kubeconform 105/105) pass. Chờ chủ hạ tầng tạo và duyệt plan lần hai.
- 2026-12-21 · D3a [~] · tf:fmt, tf:validate, deploy:lint (ShellCheck, Helm render 2 chart, kubeconform 10/10), lint, test:unit pass, gen sạch. B2 đã duyệt deps, tf:init và tf:plan staging. Plan lần một với -var-file=terraform.tfvars đã ignore thành công (+6, sửa 0, xoá 0). Chờ chủ VPS xác nhận hai lần apply và kiểm tra platform theo runbook.
- 2026-12-21 · PM-014 · Đã dừng tiến trình checkin còn giữ cổng 3002 sau lượt thử; không ảnh hưởng mã nguồn.
- 2026-12-21 · PM-014 · F3 dùng admission thủ công trong CI và kiểm tra GET queue qua reload. Lint, test:fe, Buf lint pass. F3 30/30 và 5 bộ E2E liên tiếp pass (25/25, checkin local tạm dùng 3004).
- 2026-12-21 · D2 · Hoàn tất: 4 image multi-arch sha-26cd80c trên ECR; PM-012, PM-013 đã sửa

- 2026-12-16 · D2 PM-012 · Thay bản vá cross-spawn trong npm bằng cách xoá npm, npx, Corepack và Yarn khỏi runtime web/checkin. CR-004 ghi việc gỡ override Tomcat và Netty. deploy:lint pass, images:build 4/4 arm64 và images:run web/checkin đã duyệt. Hai /healthz trả 200 đúng SHA 5bb4f49, web / và checkin /login trả 200. Đã dừng hai container thử nghiệm.

- 2026-12-16 · D2 PM-013 · F4 --repeat-each=3 với checkout 072041f tách riêng bằng git archive (Taskfile chỉ thêm chuyển tiếp CLI, dùng chung dịch vụ dev) qua đăng nhập 3/3, pass 2/3 vì AC4 431,2 ms lượt đầu. D2 trước sửa thiếu checkbox staff 3/3. Sau sửa 2/3 rồi chạm hạn mức OTP buyer. Chờ hồi token và chạy lại nguyên bộ pass 3/3 (272,9 / 169,4 / 137,0 ms).

- 2026-12-16 · D2 sau merge 90abf5c · PM-012 đối chiếu 18 phát hiện CRITICAL (9 CVE) của Images. Nâng Tomcat 10.1.63, Netty 4.1.142.Final, cross-spawn 7.1.2 trong npm. Hai ngoại lệ spring-webmvc 6.2.19 hết hạn 2027-02-28. Đã duyệt gh run list/view, task deps, dev, test:integration, images:build và E2E. Lint, deploy:lint, smoke, 78 unit Java, 104 Vitest, 99 IT, 4 image arm64 và proxy.spec.ts pass. Giữ [~] chờ Trivy amd64 và ECR trên CI. F3 flaky ở queue.spec.ts:21, theo dõi riêng.

- 2026-12-16 · D2 review · Giới hạn proxy local, sửa buffering do nén Next, cập nhật Turnstile CI và TODO ingress D3. task lint, 104 Vitest và task e2e -- proxy.spec.ts (B2 đã duyệt, checkin standalone) pass. Sau review, task images:build và task images:run từng app (B2 đã duyệt) pass trên arm64. Cả 4 /healthz trả 200 đúng SHA 072041f, web /, checkin /login và cả hai /api/healthz với LOCAL_API_PROXY=true đều trả 200. Đã dừng 4 container ứng dụng.
- 2026-12-16 · D2 · lint, test:unit (78 Java, 102 Vitest), gen sạch, tf:fmt, tf:validate và deploy:lint (hadolint 2.14.0) pass. B2 đã duyệt deps, test:integration, images:build và images:run từng app đều pass. Bốn image arm64 chạy read-only, /healthz 200 cùng X-App-Version 072041f, hai proxy 200. Giữ [~] chờ chủ hạ tầng plan/apply DescribeImages và CI xác nhận Trivy, SBOM, push và digest 4 index ECR.

- 2026-12-16 · D1 · Hoàn tất: bootstrap apply, state trên S3, OIDC check xanh sau khi sửa immutable subject (PM-011)

- 2026-12-16 · D1 · PM-011 chuyển trust sang immutable subject. tf:fmt và tf:validate đạt, Checkov 49 đạt và 6 bỏ qua. tf:plan STACK=bootstrap (B2 đã duyệt) dừng ở validation vì tfvars local còn <owner_id>. Sau khi cập nhật prefix, chạy lại plan (B2 đã duyệt) đạt 0 thêm, 3 sửa, 0 xoá, chỉ đổi sub trong assume_role_policy của ba role CI. Chờ apply và kiểm tra OIDC.

- 2026-12-15 · D1 · Sửa IAM, backend và tên bucket state. tf:fmt, tf:init (B2), tf:validate với backend local đạt, TFLint sạch, Checkov 49 đạt và 6 ngoại lệ cũ. tf:plan STACK=bootstrap (B2) lỗi refresh SSO vehub-readonly, đã khôi phục backend.tf. Chờ đăng nhập lại và plan local.

- 2026-12-15 · D1 · tf:fmt, tf:init STACK=bootstrap (B2 đã duyệt), tf:validate và TFLint pass. Checkov 41 pass, 6 ngoại lệ chỉ cho permissions boundary, lý do trong iam.tf. Chờ người dùng tạo terraform.tfvars trước khi xin tf:plan. Chưa apply, import, chuyển state hoặc kiểm tra AWS, DNS, OIDC và email.

- 2026-12-12 · M4.4 · Đóng theo phạm vi; baseline đầy đủ chuyển sang M4.5 (người dùng tạm dừng để làm deployment).

- 2026-12-11 · M4.4 · Baseline laptop và full, SHA `f230df0344db18df851063df91c70d7097a4632e`, dừng sau hai lượt spike laptop. Cả hai PASS AC10 và `task load:verify`, user dev 93 → 93. Lượt một IP FAIL ngưỡng `unexpected_5xx` với 1.049 HTTP 503 ở poll. Các kịch bản còn lại và full chưa đo. `task lint` PASS. Giữ `[~]`. [PM-010](docs/postmortems/PM-010-spike-single-ip-redis-timeout.md)

- 2026-12-11 · M4.4 · PM-009 đã sửa bằng token bucket Lua theo ADR-011. Lint, unit và integration 99/99 pass. Spike laptop nhiều IP và một IP cùng PASS AC10, p95 join 7,18/6,23 ms, lỗi join 0%, EVAL/request 0,000006/0. Cả hai `task load:verify` PASS, user dev 93 → 93. Giữ `[~]` vì bộ baseline laptop/full còn các kịch bản chưa đo.

- 2026-12-11 · M4.4 · Spike laptop, SHA `31b2ba42d93d1226020c748d2c476f5c3bdc09a9`, AC10 FAIL với p95 join 8.000,71 ms và lỗi join 33,09%. Lỡ 192.270 mốc poll, dropped iterations 0. `task load:verify` PASS, user dev 93 → 93. Giữ `[~]`, chờ phân loại 635 phản hồi 5xx trước khi chạy tiếp.

- 2026-12-11 · M4.4 · Queue lưu cấu hình phòng chờ trong PostgreSQL và tự phục hồi sau FLUSHDB. Buf lint, gen, lint và unit pass, Vitest xác nhận tự join sau xác minh mới, integration 95/95 pass. Smoke flush cấp queueId mới sau 24,041 giây, hold dùng token cũ trả 201, tồn kho khớp sau 20 giây, `task load:verify` pass, user dev 93 → 93. Giữ `[~]` chờ baseline full.

- 2026-12-11 · M4.4 · Sửa phản hồi Redis outage thành 503 Problem `service_unavailable`, retry sau 5 giây. `task lint`, `task test:unit` và `task test:integration` (94/94, gồm AC12 pause Redis) pass. Smoke chaos pass 3/3 probe hold, p95 1,81 giây. Redis khớp PostgreSQL sau 1 giây, `task load:verify` pass, user dev 93 → 93. Giữ `[~]` chờ baseline full.

- 2026-12-10 · M4.4 · Chốt tải theo SPEC (20.000 người/60 giây, 5.000 vé), mô phỏng theo request, ngưỡng theo SPEC + bất biến.

- 2026-12-10 · M4.4 · Lint, unit, gen không tạo diff contract và k6 inspect 4/4 pass. Smoke spike, booking, webhook pass. Chaos AC12 pass, Redis khớp PostgreSQL sau 1 giây và rate-limit fail-open hoạt động. Probe hold trả HTTP 500 thiếu Problem có mô tả, nên smoke chaos fail. `task load:verify` pass, 4/4 chữ ký sai bị từ chối, user dev 93 → 93. Giữ `[~]` chờ số liệu full và xử lý kết quả kiểm tra Problem.

- 2026-12-10 · M4.3 · Compose config, `task lint`, `task test:unit` (75 Java, 99 Vitest) và `task test:integration` (93/93, gồm AC13) pass. `task gen` không tạo diff contract. `task deps` xác nhận SHA-256 của agent 2.33.0. `task infra:up`, `task obs:up`, `task seed`, `task dev` với agent bật, `task smoke`, `task obs:smoke` và `task e2e` (F1–F4) pass. Prometheus báo target UP, Grafana trả dashboard Ticketbox qua API và log JSON có `trace_id`, `span_id`.

- 2026-12-10 · M4.3 · Chốt bind management trên Linux và quy tắc nhãn theo xác nhận của người dùng

- 2026-12-10 · M4.2 · Buf lint và breaking, `task lint`, `task test:unit` (71 Java, 99 Vitest) và `task test:integration` (92/92, đã duyệt, gồm 6 ca E12) pass. `task gen` chạy lại giữ nguyên contract sinh. `task deps`, `task infra:up`, `task seed`, `task dev` với Turnstile fake và hạn mức E2E qua biến môi trường, rồi `task smoke` đều pass. `task e2e` pass F1–F4 sau khi fixture F4 đợi lượt đồng bộ đầu tiên trước khi ngắt mạng. AC4 đạt 188,8 ms. `task e2e:screens` pass 4/4, đã kiểm tra ảnh đăng nhập và phòng chờ trước và sau khi vào hàng ở 1280px và 375px.

- 2026-12-10 · M4.1 · Buf lint, `buf breaking` với `origin/main`, `task lint:fe`, `task test:fe`, `task lint` và `task test:unit` pass. `task gen` chạy lại không đổi contract sinh. `task infra:up`, `task seed` và `task test:integration` (86/86, đã duyệt) pass, gồm E7, 1.000 lượt join và scheduler song song. `task dev` chạy với TTL giữ vé 20 giây và tạm tắt cấp lượt tự động cho F3. `task smoke`, `task e2e` (4/4) và `task e2e:screens` (4/4) pass, đã kiểm tra ảnh `phong-cho-1280.png` và `phong-cho-375.png`.

- 2026-12-10 · M4.1 · CR-003 theo xác nhận của người dùng

- 2026-12-09 · fix · Tách SMTP (OTP và vé), MinIO (ảnh bìa) và Meilisearch (khởi tạo, cập nhật, rebuild) khỏi transaction JDBC. Giữ phát lại at-least-once và dấu gửi email; lease Redis tuần tự hóa gửi theo đơn và ghi chỉ mục. Kiểm tra lại trạng thái bản nháp trong transaction ngắn sau upload. Rà toàn bộ stream JDBC/jOOQ, không còn stream giữ kết quả JDBC mở. `task lint`, `task test:unit`, `task test:integration` (82/82, đã duyệt) và `task e2e` (3/3, đã duyệt) pass.

- 2026-12-09 · fix · Sửa rò kết nối JDBC khi đọc Vé của tôi. Log dev cũ ghi `total=20, active=20, idle=0, waiting=11`. Chạy lại `task dev` + `task e2e` với leak detection 10 giây, stack trace Hikari đi từ `JdbcTemplate.queryForStream` qua `TicketShowtimes.find` đến `MyTicketsController.listMyTickets`. Dùng truy vấn `list()` để giải phóng kết nối, bật leak detection cho dev/test, đặt timeout lấy kết nối 5 giây và tắt open-in-view. `task lint`, `task test:unit`, `task test:integration` (80 test, đã duyệt) pass. IT pool 10 chạy 100 yêu cầu cùng job quét hết hạn và đối soát, số kết nối active về 0. `task dev` mặc định và `task smoke` pass. `task e2e` pass 3/3 với TTL giữ vé 20 giây và cấu hình mặc định 4 worker, pool 20. Lượt E2E sau sửa không ghi cảnh báo leak hoặc timeout JDBC.

- 2026-12-09 · M3.2 · Bổ sung qrVersion vào manifest (thêm trường, buf breaking pass) theo xác nhận của người dùng.

- 2026-12-09 · M3.2 · `task lint:fe`, `task test:fe`, Buf lint, `task lint` và `task test:unit` pass (63 test backend/kiến trúc, 91 Vitest). Chạy lại `task gen` không tạo thêm diff. `task deps`, `task infra:up`, `task seed` và `task test:integration` (đã duyệt, 78 test) pass. IT xác nhận danh sách suất theo BTC, buyer nhận danh sách rỗng và ETag đổi khi chỉ đổi phiên bản QR. Sau khi khởi động lại dev với TTL giữ vé 20 giây, 2 worker JobRunr và pool JDBC 40 kết nối, `task smoke`, `task e2e` (3/3) và `task e2e:screens` (3/3) pass. F4 tải lại trang ngoại tuyến và hiển thị kết quả sau 131,1 ms trên Chromium, từ chối QR sửa và đồng bộ `usedAt` khi có mạng. Đã kiểm tra ảnh `test-results/screens/08-checkin-390.png` ở 390×844.

- 2026-12-09 · M3.1 · Tách E8 và E9 phía server thành hai lớp IT riêng theo tên yêu cầu. `task lint` và `task test:integration` (B2, đã duyệt) pass.

- 2026-12-09 · M3.1 · Buf lint và breaking pass. Chạy lại `task gen` không tạo thêm diff. `task lint` và `task test:unit` (B1) pass, gồm 63 test backend/kiến trúc và 76 Vitest. `task infra:up`, `task seed` và `task test:integration` (B2, đã duyệt) pass với 77 test, gồm E8, E9, 50 lượt quét đồng thời, quyền truy cập và mua vé → manifest → quét. `task dev` với TTL giữ vé 20 giây, `task smoke` và `task e2e` (2/2, F1/F2/E5) pass.

- 2026-12-09 · Phase 2b · Người dùng duyệt 37 ảnh e2e:screens (M2.8–M2.11). Mã rút gọn ORD-/HLD- lấy 6 ký tự cuối UUIDv7. Đóng M2.11 và CR-002.

- 2026-12-09 · M2.11 · `task lint:fe`, `task test:fe` (74 Vitest), Buf lint, `task lint` và `task test:unit` pass. `task gen` không tạo diff. `task infra:up`, `task seed`, `task dev` (TTL giữ vé 20 giây), `task smoke`, `task e2e` (2/2, F1/F2/E5), `task e2e:screens` (2/2) pass. Đã kiểm tra 18 màn ở 1280px và 375px, không focus và không tràn viewport, lưu 37 ảnh tính cả header đã đăng nhập. Ảnh 06 dùng số liệu dev, mã đơn UUID, có Làm mới và Xem thêm. Ảnh 07 có một mục chờ duyệt mỗi hàng đợi, bìa thay thế và mô tả thật. Giữ M2.11 ở `[~]` chờ người dùng duyệt bộ ảnh để đóng Phase 2b.

- 2026-12-09 · M2.10 · `task lint:fe`, `task test:fe` (71 test), Buf lint, `task lint` và `task test:unit` pass. `task gen` không tạo diff. `task infra:up`, `task seed`, `task dev` (TTL giữ vé 20 giây), `task smoke`, `task e2e` (2/2, F1/F2/E5) và `task e2e:screens` (3/3) pass. Đã đối chiếu tám ảnh M2.10 trong `test-results/screens/` ở 1280px và 375px. Mẫu dev dùng ảnh thay thế, miễn phí dịch vụ và không có số điện thoại. Đồng hồ checkout ở trạng thái danger do TTL kiểm thử. Trang kết quả được chụp khi chờ phản hồi đơn. Vé của tôi hiện QR ký số và vé phát hành thật trong môi trường dev.

- 2026-12-09 · M2.9 · Chụp lại trang chủ và tìm kiếm ở 1280px/375px khi chưa đăng nhập và không có phần tử đang focus. Thêm `header-logged-in-1280.png` trước bước kiểm tra bàn phím. `task lint:fe` và `task e2e:screens` (3/3) pass.

- 2026-12-09 · M2.9 · `task lint:fe`, `task test:fe` (65 test), Buf lint, `task lint` và `task test:unit` pass. `task gen` không tạo diff. `task infra:up`, `task seed`, `task dev` (TTL giữ vé 20 giây cho F2), `task smoke`, `task e2e` (F1/F2) và `task e2e:screens` (3/3) pass. Ảnh trang chủ và tìm kiếm ở 1280px/375px nằm trong `test-results/screens/`. Playwright xác nhận Enter tìm "nhac" ra hai sự kiện Nhạc và Esc đóng menu avatar, trả focus về chip. Đối chiếu ảnh 01: dữ liệu dev cho bốn thẻ, dùng ảnh thay thế và chip đã đăng nhập. Ở 375px, ô thành phố xuống hàng, dải danh mục cuộn ngang, ảnh nổi bật lên trên và lưới về một cột theo UI_SPEC.

- 2026-12-09 · M2.8 · Trả lời câu hỏi mở: người dùng áp Spotless cho OrderingIT trong commit riêng `style(test)` (lỗi định dạng còn sót từ M2.7). `task lint` pass. Đóng M2.8.

- 2026-12-09 · fix · Đặt mặc định 4 worker JobRunr và pool Hikari 20 kết nối, cho phép cấu hình qua môi trường. IT xác nhận job quét hết hạn chạy cùng 50 request đọc đơn thành công với timeout lấy kết nối 3 giây và vé được trả về kho. `task lint`, `task test:unit` và `task test:integration` pass. Đã khởi động `task dev` và `task smoke` pass.

- 2026-12-09 · M2.8 · task lint pass sau khi áp Spotless cho OrderingIT (commit riêng).

- 2026-12-09 · M2.8 · `task lint:fe`, `task test:fe` (56 test), Buf lint, `task test:unit` và kiểm tra hex pass. `task gen` chạy xong, không tạo diff contract. `task deps`, `task infra:up`, `task seed`, `task dev`, `task smoke` và `task e2e` (F1/F2) đã kiểm tra. `task e2e:screens` pass 3/3, chụp 16 ảnh trong `test-results/screens/`. Ảnh Admin dùng trạng thái hàng đợi trống của DB local. Đã khởi động lại dev với 4 worker JobRunr sau khi cạn pool JDBC và xác nhận smoke pass. M2.8 giữ `[~]` vì lỗi Spotless đã ghi ở Câu hỏi mở.

- 2026-12-08 · CR-002 · Cập nhật tài liệu, không đổi code. Bộ thiết kế mới (UI_SPEC bản CR-002, ảnh `docs/design/screens/01–08`). Thêm Phase 2b (M2.8–M2.11) trước Phase 3. M3.2 và M4.1 dựng thẳng theo bản mới.

- 2026-12-08 · M2.7 · `task lint:fe`, `task test:fe` (25 Vitest), Buf lint và breaking, `task lint` và `task test:unit` pass, gồm kiểm tra Spring Modulith. `task gen` sinh lại không đổi. `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt, 71 test). Hai bài dashboard kiểm tra đối chiếu doanh thu và tồn kho, phân quyền, che thông tin, một lượt gọi mỗi service và cursor với các đơn trùng thời điểm tạo. `task dev` với `TICKETBOX_HOLD_TTL=20s`, `task smoke` và `task e2e` pass, gồm F1 và F2.

- 2026-12-08 · M2.6 · Buf lint và breaking, `task lint`, `task test:unit` (23 Vitest, gồm điều hướng sau OTP) và `task test:integration` (B2, đã duyệt, 69 test) pass. `task gen` sinh lại không đổi. `task infra:up`, `task seed`, `task dev` với `TICKETBOX_HOLD_TTL=20s` và `task smoke` pass. Đã cài trình duyệt và chạy `task e2e` (B2, đã duyệt): F1/AC1/E5 mua hai vé có QR trong ứng dụng và email Mailpit, chỉ một yêu cầu tạo đơn khi bấm đúp; F2 hết hạn, quay lại chi tiết và trả vé về kho.

- 2026-12-08 · M2.5 · `task lint:fe`, `task test:fe`, `task lint`, Buf breaking và `task test:unit` pass, gồm Spring Modulith. `task gen` sinh lại không đổi. `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt), tổng 68 test. AC1 chạy qua API giữ chỗ và tạo đơn, trang thanh toán giả thật, API vé và Mailpit. Test giao diện kiểm tra QR, banner và polling. Firefox trên web dev xác nhận chuyển hướng đăng nhập từ `/me/tickets?paid=1` và giữ lại URL đích. AC8 đối chiếu `sold_qty` với vé đã phát hành cho hai hạng vé sau tám đơn song song. `task dev` khởi động đủ ba ứng dụng và `task smoke` pass.
- 2026-12-08 · M2.5 · DB dev tạo trước M2.5 cần reset (xoá volume postgres, task infra:up, task seed) để kiểm AC8 bằng tay. Ngoại lệ seed cho `tickets` và `sent_notifications` theo AGENTS.md mục 2 quy tắc 8: vé phải khớp với đơn paid và `sold_qty`, còn dấu gửi email chỉ được ghi khi SMTP báo thành công.

- 2026-12-07 · M2.4 · Buf lint, Buf breaking, `task lint:fe`, `task test:fe`, `task lint` và `task test:unit` pass, gồm Spring Modulith, NoCrossSchemaAccessTest và kiểm tra URL thanh toán bị sửa. `task gen` sinh lại không đổi. `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt), tổng 66 integration test, gồm AC9/E3, E4a/E4b và 50 lượt webhook tranh với job hết hạn không oversell. `task dev` đã khởi động backend, web và mock-payment. `task smoke` pass cả ba dịch vụ.
- 2026-12-07 · M2.3 · Buf lint, Buf breaking, `task lint` và `task test:unit` pass, gồm 36 cặp chuyển trạng thái, Spring Modulith và NoCrossSchemaAccessTest. `task gen` sinh lại không đổi. `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt), tổng 60 integration test, gồm 6 bài OrderingIT kiểm tra E5, E6, TTL JobRunr và phát lại HoldReleased. `task dev` đã khởi động backend, web và JobRunr. `task smoke` pass.
- 2026-12-07 · M2.3 · Ngoại lệ AGENTS.md mục 2 quy tắc 8 theo yêu cầu milestone: không seed bảng Ordering vì đơn paid phải khớp sold_qty của Inventory và vé phát hành ở M2.5.
- 2026-12-07 · M2.2 · `task lint` và `task test:unit` pass (B1). `task gen` không tạo diff. `task deps`, `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt). Cả 54 integration test pass, gồm AC2 với TTL 2 giây, E2, 50 lượt confirm tranh với hết hạn và AC7 với 200 luồng. `task dev` khởi động web, backend và JobRunr. `task smoke` pass.
- 2026-12-07 · M2.2 · Đối soát hạng vé của suất bookable khi `sale_ends_at > now() - hold-ttl`. Khoảng đệm cấu hình phủ lượt giữ chỗ sát giờ đóng bán. Giữ nguyên contract Inventory.
- 2026-12-07 · M2.2 · `task lint:fe` và `task test:fe` pass. Tạm dừng triển khai để làm rõ nguồn giờ bắt đầu suất cho job đối soát.
- 2026-12-06 · M2.1b · Buf lint, Buf breaking, `task lint` và `task test:unit` pass, gồm Spring Modulith và NoCrossSchemaAccessTest. `task gen` chạy lại không đổi. `task infra:up`, `task seed` và `task test:integration` pass (B2, đã duyệt). Cả 45 integration test pass, gồm kiểm tra giữ chỗ trước/sau duyệt, phân quyền BTC, AC7 với 200 luồng, tăng tồn kho Redis và giá sau duyệt. `task dev` khởi động web và backend, `task smoke` pass. Kiểm tra trực quan chưa thực hiện được do trình duyệt không kết nối.
- 2026-12-05 · M2.1b · Sự kiện published chỉ được tăng tổng vé, kể cả trước giờ bán. Kiểm tra sửa giá lúc draft rồi duyệt để xác nhận chỉ mục nhận giá mới.
- 2026-12-05 · M2.1b · Draft được thêm, sửa, xoá hạng vé tự do, không áp khoá E10. Inventory chỉ cho giữ chỗ sau khi catalog chuyển quyền bookable qua sự kiện Admin duyệt.

- 2026-12-05 · M2.1a · Buf lint và Buf breaking pass; `task lint` và `task test:unit` pass (B1), gồm NoCrossSchemaAccessTest và Spring Modulith. `task gen` chạy lại không đổi. `task infra:up`, `task seed`, `task test:integration` và `task dev` pass (B2, đã duyệt); `task smoke` pass (B1). 39 integration test pass, gồm E1, E2, E5, E6 và 500 virtual thread tranh 50 vé → đúng 50 hold, held_qty = 50, Redis = 0; truy vấn AC7 trả 0 dòng.
- 2026-12-05 · M1.6 · `task lint:fe`, `task test:fe`, Buf lint, `task lint` và `task test:unit` pass, gồm `ApplicationModules.verify()`. `task deps` hoàn tất, `task gen` chạy lại không đổi. `task infra:up` và `task seed` pass. `task infra:ps` xác nhận Meilisearch healthy tại `127.0.0.1:7700`. Có 28 integration test pass, gồm SearchIT kiểm tra duyệt, chuẩn hoá tiếng Việt, bộ lọc, phân trang, reindex hai lần và phát lại sau khi Meilisearch khởi động lại. `task dev` và `task smoke` pass. Trên Chrome, tìm `nhac` từ header ra hai sự kiện Nhạc. Chọn Hội thảo cập nhật URL và hiện trạng thái rỗng, bộ lọc Giá tắt với nhãn M2.1.

- 2026-12-05 · M1.5 · `task lint:fe`, `task test:fe`, Buf lint, `task lint` và `task test:unit` pass, gồm `ApplicationModules.verify()`. `task gen` sinh lại không đổi. `task infra:up`, `task seed`, `task test:integration`, `task dev` và `task smoke` chạy thành công. 27 bài integration pass, gồm 6 bài AdminReviewIT kiểm tra AC3, phân quyền, tranh chấp, rollback và phát lại. Kiểm tra giao diện trực quan còn bỏ ngỏ do công cụ trình duyệt không kết nối được.

- 2026-12-05 · M1.5 · Organizer và catalog phát sự kiện review trong transaction của module sở hữu. Event Publication Registry lưu sự kiện để admin ghi audit idempotent trong transaction riêng. M1.6 có thể dùng EventReviewed với action approve.

- 2026-12-05 · M1.3 · `task lint:fe`, `task test:fe` và Buf lint pass trong sandbox. `task gen` sinh lại không đổi. `task infra:up`, `task seed`, `task lint`, `task test:unit`, `task test:integration` và `task smoke` pass ngoài sandbox, đã duyệt. 21 integration test pass, gồm 4 bài PublicCatalogIT, và `ApplicationModules.verify()` pass. Với `task dev`, Chrome hiển thị đủ 3 sự kiện seed, lọc Hội thảo qua URL, mở chi tiết Đêm nhạc sống có hai suất diễn và hiện trang 404 cho slug lạ. Cache fetch chi tiết của Next.js ghi revalidate 60 giây và giữ nguyên thời điểm ghi khi chạy lại smoke trong thời hạn cache.

- 2026-12-05 · M1.4 · Bỏ UID 0 để MinIO dev chạy bằng user mặc định của image Chainguard. Thư mục dữ liệu trên volume cũ không ghi được bằng user đó, nên Compose tạo volume `minio-data-nonroot` và gắn vào `/data`. `task infra:up`, `task infra:ps` và `task test:integration` pass ngoài sandbox, đã duyệt. MinIO healthy và bài upload ảnh pass.

- 2026-12-05 · M1.4 · Chuyển dev và Testcontainers sang hai image MinIO Chainguard ghim digest từ tag `latest` ngày 2026-12-05 theo ADR-003. Compose dùng `mc` để tạo bucket và kiểm tra health, giữ volume hiện có với UID 0. `task infra:up`, `task infra:ps` và `task test:integration` pass ngoài sandbox, đã duyệt. MinIO healthy, log xác nhận API 9000 và console 9001. Cả 7 bài OrganizerIT pass, gồm upload và đọc lại ảnh từ MinIO.

- 2026-12-05 · M1.4 · `task lint:fe`, `task test:fe` và Buf lint pass trong sandbox. `task deps`, `task gen`, `task infra:up`, `task infra:ps`, `task seed`, `task lint`, `task test:unit`, `task test:integration` và `task smoke` pass ngoài sandbox, đã duyệt. Sinh lại contract không đổi. MinIO healthy sau khi tạo bucket. Bảy OrganizerIT pass với Postgres, Redis và MinIO thật, và `ApplicationModules.verify()` pass. Với `task dev`, đã đăng nhập bằng OTP trên Chrome, xem đủ ba sự kiện seed và mở chi tiết Đêm nhạc sống với hai suất diễn.

- 2026-12-04 · CR-001 · Cập nhật tài liệu, không đổi code.

- 2026-12-04 · M1.1 · `task lint:fe`, `task test:fe` và Buf lint pass trong sandbox. `task deps`, `task gen`, `task infra:up`, `task seed`, `task lint`, `task test:unit`, `task test:integration` và `task smoke` pass ngoài sandbox, đã duyệt. Sinh lại contract không đổi. Testcontainers kiểm tra khoá sau 5 lần sai, cooldown cho cả hai loại email, TTL, OTP dùng một lần, refresh xoay vòng và thu hồi family, chữ ký JWT và `/me`. Với `task dev`, đã lấy OTP từ Mailpit, đăng nhập buyer trên Chrome, tải lại để khôi phục phiên và đăng xuất.

- 2026-12-04 · M1.1 · Chốt cooldown 60 giây theo email trim + lowercase, giống nhau cho mọi tài khoản. Yêu cầu được chấp nhận trả cùng nội dung 202. Cooldown và khoá sau 5 lần sai trả 429 với mã tương ứng, `Retry-After` và `retryAfterSeconds`. Khi đang khoá, không gửi OTP.

- 2026-12-04 · M0.6 · Người dùng xác nhận CI xanh trên PR, gồm bản sửa token cho các action cài công cụ. Đóng milestone.

- 2026-12-04 · M0.6 · Truyền `GITHUB_TOKEN` cho `arduino/setup-task` trong ba workflow để tránh giới hạn API khi tải Task từ GitHub Releases. Cả ba workflow đã khai báo `permissions: contents: read`.

- 2026-12-04 · M0.6 · Kiểm kê từ migration và cấu hình Flyway hiện có: `app.flyway_schema_history`, `queue.flyway_schema_history`, `inventory.flyway_schema_history`, `checkin.flyway_schema_history`. Mỗi schema chỉ có bảng lịch sử Flyway sau khi migrate, chưa có bảng nghiệp vụ để seed.
- 2026-12-04 · M0.6 · `task infra:up` healthy. `task seed` lần đầu áp dụng bốn migration chỉ chứa chú thích, lần hai cả bốn schema đều báo đã cập nhật. `task lint`, `task test:unit`, `task test:integration` và `task gen` pass ngoài sandbox sau khi được duyệt. Testcontainers xác nhận lịch sử Flyway của profile `test` không có migration seed. Code sinh không đổi.

- 2026-12-04 · M0.5b · Đã đối chiếu ảnh trang chủ với bố cục và CSS của header, footer và khung trang. Lint và test frontend pass trong sandbox. `task lint`, `task test:unit` và `task gen` pass ngoài sandbox sau khi được duyệt, code sinh không đổi.

_(Mỗi milestone xong ghi một dòng: ngày · milestone · tóm tắt · ghi chú.)_

- 2026-12-03 · M0.1 · Chờ xác nhận PostgreSQL, Redis và Mailpit healthy. Taskfile hiện còn thiếu `infra:up`, `infra:down`, `infra:ps`, `test:unit` và `test:integration` theo checklist M0.1 mới.
- 2026-12-03 · M0.1 · Hoàn tất Taskfile và kiểm tra cấu hình Compose. `task infra:up` và `task infra:ps` xác nhận PostgreSQL, Redis và Mailpit healthy. Các task test và gen báo chưa có bộ test hoặc contract ở milestone này.
- 2026-12-03 · M0.2 · Backend skeleton đã triển khai. `task test:integration` pass, `task dev` trả `{"status":"UP"}` ở `/actuator/health`, `task gen` không tạo diff. Lint và unit test pass ngoài sandbox sau khi được duyệt, chờ xác nhận tiêu chí đóng milestone.
- 2026-12-03 · M0.2b · `task progress`, `task lint:fe` và `task test:fe` chạy trong sandbox. `task deps`, `task lint` và `task test:unit` pass ngoài sandbox sau khi được duyệt, cache Gradle nằm trong `.cache/gradle` và `task gen` không tạo diff. Repo chưa có workspace frontend hoặc contract proto để chạy pnpm và buf.
- 2026-12-03 · M0.3 · `task deps`, `task gen`, `task lint` và `task test:unit` pass ngoài sandbox sau khi được duyệt. `task gen` chạy offline, lần chạy lại không tạo diff. Lint và kiểm tra TypeScript cùng `buf lint` pass trong sandbox. `buf breaking` chạy được với snapshot đầu tiên làm mốc.
- 2026-12-03 · M0.4 · Kiểm tra ngược: `task test:unit` FAIL đúng tại `HotModulesIsolationTest` (inventory) và `ModulithStructureTest` khi class trong `backend/core` tham chiếu `inventory.internal`. Sau khi gỡ vi phạm, `task lint` và `task test:unit` PASS ngoài sandbox, đủ 7 ca kiểm tra kiến trúc. `buf breaking` so với `origin/main` pass và `task gen` không tạo diff. chờ CI xanh trên PR.
- 2026-12-03 · M0.4 · Người dùng xác nhận CI xanh trên PR. Hoàn tất milestone.
- 2026-12-04 · M0.2 · Đóng: lint + test:unit pass ngoài sandbox (đã duyệt)
- 2026-12-04 · M0.5 · Chờ chốt đường dẫn health trước khi triển khai và chạy kiểm tra.
- 2026-12-04 · M0.5 · Mở rộng phạm vi theo xác nhận của người dùng. Backend phục vụ trực tiếp `GET /healthz` dựa trên Actuator, giữ `/actuator/health` cho vận hành và dùng rewrite chung trên web.
- 2026-12-04 · M0.5 · `task lint:fe` và `task test:fe` pass trong sandbox. `task lint`, `task test:unit` và `task gen` pass ngoài sandbox sau khi được duyệt, code sinh không đổi. `task smoke` pass với phiên dev ban đầu. Phiên dev khởi động lại bị trùng cổng 3000 và 8080, nên smoke lần sau vẫn dùng phiên cũ. Chờ smoke với phiên dev mới và build trên CI vì sandbox chặn Turbopack mở cổng nội bộ.
- 2026-12-04 · M0.5 · Đóng milestone theo yêu cầu của người dùng.

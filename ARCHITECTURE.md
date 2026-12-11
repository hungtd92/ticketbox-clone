# ARCHITECTURE — Ticketbox Clone

> Tài liệu kỹ thuật. Trả lời câu hỏi **làm thế nào**.
> Chức năng và tiêu chí hoàn thành xem `SPEC.md`. Thứ tự làm việc xem `IMPLEMENTATION_PLAN.md`.

## 1. Tổng quan

- **Kiểu kiến trúc:** Spring Boot **modular monolith**. Ba **core nóng** (Queue, Inventory, Check-in) được tách tường minh ngay từ đầu để sau này viết lại bằng **Go (Gin + gRPC)** mà không phải đổi contract.
- **Nguyên tắc chịu tải:** tách lượt mua thành 3 pha **hàng đợi → giữ chỗ → thanh toán**, để đợt tải đột biến không chạm tới phần cần tính nhất quán.
- **Nguồn sự thật:** PostgreSQL. Redis chỉ giữ trạng thái tạm (hold, hàng đợi, rate limit, OTP).
- **Side effect:** chỉ đi qua domain event (outbox) hoặc delayed job, không gọi trực tiếp trong transaction.

```text
 Web người mua      Web BTC và Admin      PWA check-in
 (Next.js)          (Next.js)             (Next.js PWA)
        \                 |                    /
         +--------- Edge: Caddy / CDN, Turnstile, rate limit, TLS
                          |
        +-----------------------------------------------+
        | API: Spring Boot modular monolith             |
        |  [Queue]* [Inventory]* [Check-in]*            |   * = core nóng, sẽ tách sang Go
        |  Catalog  Ordering  Payment  Ticketing        | <---> Cổng thanh toán (mock / VNPay)
        |  Organizer  Admin  Notification               |
        +-----------------------------------------------+
           |            |             |            |
      PostgreSQL      Redis      Meilisearch     MinIO
           |
   Event Publication Registry (outbox) --> [Kafka từ V2] --> Listener + JobRunr
                                                            (email, QR, nhả hold, analytics)
```

## 2. Tech stack

| Tầng | Chọn | Ghi chú |
|---|---|---|
| Web buyer + organizer + admin | Next.js (App Router), TypeScript, Tailwind, shadcn/ui | SSR/ISR cho trang sự kiện |
| State / data fetching | TanStack Query, Zustand | Poll trạng thái hàng đợi và đơn hàng |
| Check-in app | PWA (Next.js) + `@zxing/browser`, IndexedDB | Chạy offline |
| Backend | Java 21 + Spring Boot 3, bật virtual threads | `spring.threads.virtual.enabled=true` |
| Modular monolith | Spring Modulith + Gradle multi-project | Core nóng là subproject riêng |
| Contract client ↔ BE | `api/openapi.yaml` (spec-first) → openapi-generator (interface Spring) + `openapi-typescript` (client FE) | Không viết controller trước khi có spec |
| Contract nội bộ core nóng | `proto/` + buf; `protobuf-java` sinh message dùng làm DTO của port | Sau này grpc-go dùng cùng file |
| Validation | Jakarta Bean Validation | |
| Database | PostgreSQL 16 | Schema: `app`, `queue`, `inventory`, `checkin` |
| Truy cập DB (core nóng) | jOOQ | Cấm JPA trong core nóng |
| Truy cập DB (CRUD) | Spring Data JPA (Hibernate) | Chỉ trong subproject `core` |
| Migration | Flyway, thư mục riêng cho từng schema | |
| Redis | Spring Data Redis + file `.lua` trong `scripts/redis/` | Không viết Lua inline trong Java |
| Outbox / domain event | Spring Modulith Event Publication Registry (JDBC) | |
| Delayed job | JobRunr (lưu trên Postgres) | Nhả hold đúng hạn |
| Event streaming (V2) | Kafka/Redpanda qua `@Externalized` | |
| Search | Meilisearch | Đồng bộ qua domain event |
| Auth | Spring Security; backend cấp JWT (EdDSA/RS256) + public JWKS; OTP lưu Redis | Google OAuth: V2 qua Next.js. Service Go sau này verify bằng cùng JWKS |
| Thanh toán | Mock gateway + VNPay sandbox (V2) | |
| File / ảnh | MinIO (AWS SDK v2) | |
| Email | Spring Mail + Mailpit (dev), Resend (prod) | |
| Chống bot / rate limit | Cloudflare Turnstile + token bucket nguyên tử bằng Redis Lua | ADR-011 |
| QR vé | Ed25519 (JCA, Java 15+) | Tương thích `crypto/ed25519` của Go |
| Observability | Actuator + Micrometer + OpenTelemetry Java agent → Grafana, Prometheus, Loki, Tempo | |
| Load test | k6 | |
| Build / CI | Gradle (Kotlin DSL), Jib, GitHub Actions; pnpm cho FE; Taskfile | |
| Test | JUnit 5, Testcontainers, Spring Modulith test, ArchUnit; Playwright (E2E) | |
| Giai đoạn tách (Phase 6) | Go: Gin (HTTP cho client) + grpc-go (nội bộ) + sqlc + go-redis | Dùng chung `proto/`, `openapi.yaml`, Lua, migration |

## 3. Cấu trúc thư mục

> Bản rút gọn. Cây đầy đủ, nội dung từng package và quy ước đặt file nằm trong **`CODEBASE.md`**. Khi hai file khác nhau, `CODEBASE.md` được ưu tiên.

```text
ticketbox-clone/
├─ AGENTS.md                        # quy tắc cho AI agent (Codex)
├─ CLAUDE.md                        # trỏ tới AGENTS.md (Claude Code)
├─ SPEC.md  ARCHITECTURE.md  IMPLEMENTATION_PLAN.md
├─ Taskfile.yml                     # infra:up|down|ps, dev, gen, lint, test:unit, test:integration, load
├─ api/openapi.yaml                 # contract REST cho client
├─ proto/ticketbox/                 # contract nội bộ của core nóng (buf)
│  ├─ queue/v1/queue.proto
│  ├─ inventory/v1/inventory.proto
│  └─ checkin/v1/checkin.proto
├─ scripts/redis/                   # hold.lua, release.lua, queue_admit.lua (Java và Go dùng chung)
├─ docs/adr/                        # Architecture Decision Records
├─ apps/
│  ├─ web/                          # Next.js: buyer + organizer + admin
│  └─ checkin/                      # PWA quét QR
├─ backend/                         # Gradle multi-project (Kotlin DSL)
│  ├─ settings.gradle.kts
│  ├─ app/                          # Spring Boot main, wiring, chọn adapter (inprocess|grpc)
│  ├─ platform/                     # security/JWT, lỗi RFC 9457, observability, Redis, JobRunr
│  ├─ contracts/                    # code sinh từ openapi.yaml và proto/ (KHÔNG sửa tay)
│  ├─ modules/                      # CORE NÓNG: mỗi thư mục là một subproject
│  │  ├─ queue/
│  │  ├─ inventory/
│  │  └─ checkin/
│  │     # mỗi core: src/main/java/.../api/      (port + adapter, public)
│  │     #           src/main/java/.../internal/ (logic, jOOQ repo)
│  │     #           src/main/resources/db/migration/<schema>/ (Flyway)
│  │     #           src/test/ (concurrency test)
│  ├─ core/                         # phần CRUD: 1 subproject, chia package theo Spring Modulith
│  │  └─ src/main/java/.../{catalog,ordering,payment,ticketing,organizer,admin,notification}
│  └─ mock-payment/                 # mock gateway (có thể chạy như app riêng)
├─ services/                        # (Phase 6) bản Go của core nóng
├─ packages/
│  ├─ api-client/                   # TypeScript client sinh từ openapi.yaml
│  └─ ui/                           # shadcn components dùng chung
├─ infra/
│  ├─ docker-compose.yml            # postgres, redis, meilisearch, minio, mailpit, grafana stack
│  └─ k6/                           # script load test
└─ .github/workflows/
```

## 4. Core nóng và hợp đồng tách sang Go

| Core | Vì sao nóng | Port (proto service) | HTTP cho client sau khi tách |
|---|---|---|---|
| Queue | Hàng chục nghìn request/giây lúc mở bán, chủ yếu là poll vị trí | `QueueService`: `Join`, `GetStatus`, `ConfigureShowtime` | Gin: `/showtimes/{showtimeId}/queue/join`, `/queue/{queueId}` |
| Inventory | Mọi lượt giữ chỗ tranh nhau cùng vài dòng `ticket_types` | `InventoryService`: `Hold`, `Release`, `Confirm`, `GetAvailability` | Gin: `/holds`, `/showtimes/{id}/availability` |
| Check-in | Hàng nghìn máy quét đồng bộ cùng lúc khi mở cửa | `CheckinService`: `GetManifest`, `SubmitScans` | Gin: `/checkin/...` |

**7 quy tắc bắt buộc cho core nóng:**

1. **Gradle subproject riêng.** Chỉ package `api` (port + DTO) là public; phần còn lại nằm trong `internal`.
2. **Port dùng message sinh từ `proto/`**, ví dụ `HoldResponse hold(HoldRequest req)`. Hôm nay dùng adapter in-process; khi tách thì thêm adapter gRPC client, chọn bằng cấu hình `ticketbox.<core>.mode=inprocess|grpc`.
3. **Schema Postgres riêng**, không foreign key hay join sang schema khác. Tham chiếu sang module khác chỉ lưu bằng ID.
4. **Chỉ dùng jOOQ**, không JPA. SQL tường minh, dịch 1-1 sang sqlc.
5. **Logic Redis nằm trong file `.lua`** ở `scripts/redis/`, Java chỉ nạp và gọi.
6. **Stateless và idempotent:** không giữ session trong bộ nhớ; mọi thao tác ghi nhận `requestId`, gọi lại nhiều lần vẫn cho cùng kết quả.
7. **Giao tiếp với module khác chỉ qua port hoặc domain event**, không gọi Spring bean của module khác và không dùng chung transaction.

**Cách tách (strangler):** viết service Go dùng chung `proto/`, `openapi.yaml`, file Lua và migration của schema đó; chạy song song với sự kiện nhỏ; so với baseline k6; chuyển `mode=grpc` và trỏ route HTTP của client qua Gin.

## 5. Luồng mua vé (kỹ thuật)

1. Trang sự kiện phục vụ từ cache/ISR.
2. `POST /api/v1/showtimes/{showtimeId}/queue/join` → Redis `ZADD` với số thứ tự từ `INCR`. Turnstile và rate limit Redis bảo vệ route (ADR-009, ADR-011).
3. Scheduler của Queue mỗi giây cho N người đầu hàng vào cửa (cấu hình được, ví dụ 200/giây), cấp `queueToken` (JWT, hạn 10 phút).
   Queue lưu cấu hình từng suất trong PostgreSQL (`queue.showtime_queue_config`). Tác vụ đối soát mỗi 30 giây dùng lease Redis theo ADR-008 để dựng lại cấu hình và tập suất cho scheduler. Vị trí chờ chỉ có trong Redis và có thể mất. Web xin vị trí mới sau `404 queue_not_found` với lượt xác minh Turnstile mới. JWT đã cấp vẫn dùng được trong thời hạn hiệu lực.
4. `POST /holds` (kèm token) → `InventoryPort.hold(HoldRequest)`:
   - Với suất yêu cầu phòng chờ, Inventory xác thực `queueToken` không trạng thái qua JWKS, kể cả khi tách sang Go ở Phase 6. Token thiếu hoặc không hợp lệ trả `403 queue_token_invalid`.
   - Chạy `hold.lua`: kiểm tra và trừ tồn kho atomic trên Redis.
   - jOOQ chạy câu guard ở mục 6.3. Không có dòng nào bị ảnh hưởng → hoàn lại Redis, ném `SoldOutException`.
   - Tạo hold TTL mặc định 10 phút. Sau commit, hẹn JobRunr job `releaseExpiredHold` đúng `expiresAt`.
5. `POST /orders` (Ordering) → order `pending`, trả `paymentUrl`.
6. Webhook (Payment): kiểm chữ ký → trong transaction của Payment: insert `payments` (unique `provider_txn_id`) và phát `PaymentSucceeded` hoặc `PaymentFailed`. Ordering nhận `PaymentSucceeded`, chuyển đơn sang `paid` và phát `OrderPaid` trong transaction riêng.
7. Listener của Ordering nhận `OrderPaid` → `InventoryPort.confirm` (held → sold) → phát `OrderConfirmed`. Ticketing phát hành vé có QR rồi phát `TicketsIssued`. Notification nhận sự kiện để gửi email (M2.5).
8. Job hết hạn và job quét mỗi 15 giây trả vé về kho cho hold còn active và đã quá hạn. Inventory phát `HoldReleased` trong transaction và khôi phục Redis sau commit. Ordering sẽ dùng event này để chuyển đơn sang `expired` (M2.3). Job đối soát mỗi phút bao phủ hạng vé bookable có giờ đóng bán sau `now - hold-ttl`.

**Ba lớp chống oversell:** Redis Lua (chặn nhanh) → guard `UPDATE` + `CHECK` constraint ở DB (lớp cuối, đúng cả khi Redis sập) → job đối soát Redis từ DB mỗi phút.

Email vé được gửi theo cơ chế at-least-once. Kênh chính để xem vé là trang Vé của tôi.

**Seatmap (V2):** khoá ghế bằng `SET seat:{id} {holdId} NX EX 600`, đẩy trạng thái qua SSE, DB dùng cột `version` khi xác nhận.

**Outbox:** module publish domain event bằng `ApplicationEventPublisher` trong transaction; Event Publication Registry ghi event vào bảng `event_publication` cùng transaction, gọi `@ApplicationModuleListener` sau khi commit. Từ V2, đánh dấu `@Externalized` để đẩy ra Kafka.

## 6. Data model

Quy ước: khoá chính UUIDv7; tiền là `bigint` (VND); thời gian là `timestamptz`.

### 6.1 Phân schema

| Schema | Bảng | Thuộc subproject |
|---|---|---|
| `inventory` | `ticket_types`, `seats` (V2), `holds` | `modules/inventory` |
| Redis (`queue:{showtimeId}:...`) | Cấu hình suất, hàng chờ, lượt vào cửa | `modules/queue` |
| `checkin` | `checkins`, `manifests` | `modules/checkin` |
| `app` | phần còn lại | `core` |

Giữa các schema **không có foreign key**. Ví dụ `app.order_items.ticket_type_id` chỉ là một cột UUID.

### 6.2 Bảng chính

| Bảng | Cột chính | Ghi chú |
|---|---|---|
| `app.users` | id, email, phone, name, role (buyer/organizer/staff/admin) | |
| `app.organizers` | id, name, status (pending/approved/suspended), payout_info | Admin duyệt |
| `app.organizer_members` | organizer_id, user_id, role (owner/manager/staff) | Phân quyền trong BTC |
| `app.venues` | id, name, address, city, lat, lng | |
| `app.events` | id, organizer_id, slug, title, category, description, cover_url, status (draft/review/published/cancelled) | |
| `app.showtimes` | id, event_id, venue_id, starts_at, ends_at, sale_starts_at, sale_ends_at, queue_enabled | |
| `inventory.ticket_types` | id, showtime_id, name, price, total_qty, sold_qty, held_qty, max_per_order | `CHECK (sold_qty + held_qty <= total_qty)` |
| `inventory.holds` | id, user_id, showtime_id, items (jsonb), status (active/confirmed/released), expires_at, request_id (unique) | |
| `inventory.seats` (V2) | id, showtime_id, ticket_type_id, section, row, number, status, hold_id, version | |
| `app.orders` | id, user_id, showtime_id, hold_id, status (pending/paid/expired/cancelled/refund_required/refunded), subtotal, discount, fee, total, expires_at, idempotency_key (unique) | |
| `app.order_items` | id, order_id, ticket_type_id, seat_id, qty, unit_price | |
| `app.payments` | id, order_id, provider, provider_txn_id (unique), amount, status, occurred_at | Chặn webhook trùng |
| `app.tickets` | id, order_item_id, owner_user_id, code, qr_payload, version, status (valid/used/transferred/void) | Mỗi vé một dòng |
| `checkin.checkins` | id, ticket_id, staff_user_id, device_id, scanned_at, result (ok/duplicate/wrong_showtime/invalid) | Log mọi lượt quét |
| `app.vouchers` (V2) | id, event_id, code, type, value, max_uses, used_count | |
| `app.resale_listings` (V3) | id, ticket_id, seller_id, price (≤ giá gốc), status | |
| `event_publication` | id, listener_id, event_type, serialized_event, publication_date, completion_date | Spring Modulith tự tạo |
| `app.jobrunr_*` | | JobRunr tự tạo. Dashboard tích hợp giữ ở trạng thái tắt vì chỉ hỗ trợ bind mọi địa chỉ. |

### 6.3 Câu guard chống oversell

```sql
UPDATE inventory.ticket_types
SET held_qty = held_qty + :qty
WHERE id = :id
  AND sold_qty + held_qty + :qty <= total_qty
RETURNING id;  -- 0 dòng trả về = hết vé
```

## 7. API contract (REST `/api/v1`)

- JSON; lỗi theo **RFC 9457 (Problem Details)** với trường `code` ổn định (ví dụ `sold_out`, `hold_expired`, `limit_exceeded`, `queue_token_invalid`).
- Mọi `POST` ghi dữ liệu **bắt buộc** header `Idempotency-Key`.
- Các endpoint trong luồng mua cần `X-Queue-Token` khi suất diễn bật hàng đợi.
- Nguồn sự thật là `api/openapi.yaml`; bảng dưới chỉ để tham khảo.

| Method | Path | Mục đích | Ghi chú |
|---|---|---|---|
| GET | `/events?city=&category=&from=&q=` | Danh sách / tìm kiếm | Cache 30–60 giây |
| GET | `/events/{slug}` | Chi tiết sự kiện + suất diễn | ISR |
| GET | `/showtimes/{id}/availability` | Số vé còn theo hạng | Đọc từ Redis, cache 1–2 giây |
| POST | `/showtimes/{showtimeId}/queue/join` | Vào phòng chờ | Trả `queueId` + vị trí |
| GET | `/queue/{queueId}` | Poll vị trí | Đến lượt thì trả `queueToken` |
| POST | `/holds` | Giữ chỗ `{showtimeId, items:[{ticketTypeId, qty}]}` | Trả `holdId`, `expiresAt` |
| DELETE | `/holds/{id}` | Huỷ giữ chỗ | Nhả ngay |
| POST | `/orders` | Tạo đơn từ hold | Trả `orderId`, `paymentUrl` |
| POST | `/payments/{provider}/webhook` | IPN từ cổng thanh toán | Kiểm chữ ký, idempotent theo `provider_txn_id` |
| GET | `/orders/{id}` | Trạng thái đơn | |
| GET | `/me/tickets` | Vé của tôi | Kèm QR payload |
| POST | `/tickets/{id}/transfer` | Tặng vé (V3) | Tăng `version`, QR cũ vô hiệu |
| POST / PATCH | `/org/events`, `/org/events/{id}` | Organizer tạo / sửa sự kiện | RBAC theo `organizer_members` |
| POST | `/org/showtimes/{id}/ticket-types` | Cấu hình hạng vé | Khoá sửa khi đã mở bán (E10) |
| GET | `/org/showtimes/{id}/stats` | Dashboard doanh thu | |
| GET | `/checkin/showtimes/{id}/manifest` | Tải manifest cho offline | Chỉ role staff |
| POST | `/checkin/scans` | Gửi lô kết quả quét | Lượt quét sớm nhất thắng |
| POST | `/admin/organizers/{id}/approve`, `/admin/events/{id}/approve` | Duyệt | Chỉ role admin |
| POST | `/auth/otp/request`, `/auth/otp/verify` | Đăng nhập OTP | Rate limit chặt |
| GET | `/.well-known/jwks.json` | Public key verify JWT | |

## 8. Auth và ranh giới bảo mật

| Ranh giới | Quy tắc |
|---|---|
| Đăng nhập | OTP email (6 số, hạn 5 phút, tối đa 5 lần thử, lưu trong Redis). Google OAuth: V2 qua Next.js |
| Token | Access JWT 15 phút + refresh token 7 ngày (httpOnly cookie, xoay vòng). Ký EdDSA/RS256, public qua JWKS |
| Phân quyền | Role trong JWT (`buyer/organizer/staff/admin`). Quyền theo tổ chức kiểm tra qua `organizer_members` ở tầng service, **không** chỉ dựa vào role |
| Queue token | JWT riêng, gắn `showtimeId` + `userId`, hạn 10 phút. Inventory từ chối nếu thiếu hoặc sai |
| Webhook | Công khai cho cổng thanh toán. Mock dùng HMAC-SHA256 trên timestamp và raw body, lệch tối đa 5 phút, idempotent theo `provider_txn_id` |
| QR vé | Payload JWS ký Ed25519 gồm `ticketId`, `showtimeId`, `version`. Private key chỉ nằm ở backend; PWA chỉ có public key |
| Manifest check-in | Chỉ staff của đúng Organizer tải được; chứa `ticketId` + trạng thái, không chứa thông tin cá nhân |
| Chống bot | Turnstile ở `queue/join`, OTP request; một lần chạy Lua cho các bucket IP và userId áp dụng cho request |
| Dữ liệu cá nhân | Không log email/số điện thoại đầy đủ; che bớt trong log |
| Secrets | Chỉ qua biến môi trường; `.env` không commit; có `.env.example` |
| Admin | Endpoint `/admin/**` chỉ role admin; mọi hành động duyệt/khoá ghi audit log |
| Service Go (Phase 6) | Verify JWT bằng cùng JWKS; gọi nội bộ qua gRPC trong mạng riêng |

## 9. Hệ thống cần dựng

Ranh giới JDBC khi gọi I/O chậm và cách dùng lease Redis cho email vé, chỉ mục tìm kiếm được quy định trong [ADR-008](docs/adr/ADR-008-jdbc-boundaries-and-redis-leases.md).

| # | Hệ thống | Loại | Công nghệ | Phase |
|---|---|---|---|---|
| 1 | Web app | Tự viết | Next.js | 0–1 |
| 2 | Backend API | Tự viết | Spring Boot modular monolith | 0–4 |
| 3 | Mock payment gateway | Tự viết | Spring (subproject `mock-payment`) | 2 |
| 4 | PWA check-in | Tự viết | Next.js PWA + IndexedDB | 3 |
| 5 | PostgreSQL | Hạ tầng | PostgreSQL 16 | 0 |
| 6 | Redis | Hạ tầng | Redis 7 | 0 |
| 7 | Mailpit | Hạ tầng | Mailpit | 0 |
| 8 | Reverse proxy | Hạ tầng | Caddy | 0 |
| 9 | Meilisearch | Hạ tầng | Meilisearch | 1 |
| 10 | MinIO | Hạ tầng | MinIO | 1 |
| 11 | Observability | Hạ tầng | Grafana, Prometheus, Loki, Tempo | 4 |
| 12 | k6 | Công cụ | k6 | 4 |
| 13 | Turnstile | Bên ngoài | — | 1, 4 |
| 14 | VNPay sandbox, Resend, Google OAuth (V2) | Bên ngoài | — | 5 |
| 15 | Kafka / Redpanda | Hạ tầng | Redpanda | 5 |
| 16 | queue-go, inventory-go, checkin-go | Tự viết | Gin + grpc-go (+ sqlc) | 6 |

Bộ tối thiểu để chạy trọn một vòng mua vé: **Web + Backend API + PostgreSQL + Redis + Mailpit + Mock payment**.

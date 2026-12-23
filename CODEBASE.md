# CODEBASE — Ticketbox Clone

> Bản đồ codebase: **file nào nằm ở đâu, thuộc module nào, được phép phụ thuộc vào đâu.**
> Ký hiệu: `[gen]` = code sinh tự động, không sửa tay · `[P6]` = chỉ có từ Phase 6 · `[V2]` = từ V2 · `[D]` = chỉ có từ Phase D (deployment, xem `docs/deployment/ROADMAP.md`).

## 0. Hướng dẫn cho AI agent

- **Đây là nguồn sự thật về vị trí file.** Trước khi tạo file mới, tìm đúng chỗ của nó trong mục 1–4. Không tự tạo thư mục cấp cao mới, không đổi tên thư mục đã có.
- **Chỉ tạo những thư mục thuộc milestone đang làm** (xem bảng ở mục 7). Ví dụ: đang làm M0.2 thì không tạo `modules/queue/internal/QueueScheduler.java`.
- **Không tạo trước `services/*-go`** khi chưa tới Phase 6. **Không tạo trước `deploy/`, `infra/terraform/` và các workflow `[D]`** khi chưa tới milestone D tương ứng.
- Tên file trong cây thư mục là **gợi ý bắt buộc về vị trí và vai trò**. Được thêm file phụ (helper, test) trong cùng package; không được đặt logic vào package khác.
- Cần thư mục hoặc module không có trong tài liệu này → ghi vào "Câu hỏi mở" của `IMPLEMENTATION_PLAN.md`, đề xuất vị trí, chờ duyệt rồi cập nhật file này.

### Quyết định: một monorepo

FE, BE, contract, hạ tầng và service Go nằm chung **một repo**. Lý do:

- Một thay đổi API (`openapi.yaml` / `proto/` → `task gen` → BE + FE) nằm gọn trong một PR, và CI kiểm được tương thích chéo.
- Agent thấy toàn bộ ngữ cảnh, làm trọn một tính năng end-to-end.
- `proto/`, `scripts/redis/` và migration được Java, TypeScript và Go dùng chung tại chỗ.

FE và BE vẫn build và deploy độc lập (CI tách theo `paths:`). **Không tách repo** khi chưa có ADR mới.

---

## 1. Cây thư mục toàn repo

```text
ticketbox-clone/
├─ AGENTS.md                          # luật cho AI agent (Codex) — nguồn duy nhất
├─ CLAUDE.md                          # @AGENTS.md + ghi chú riêng Claude Code
├─ SPEC.md                            # làm gì, edge case, acceptance criteria, out of scope
├─ ARCHITECTURE.md                    # kiến trúc, stack, schema, API, bảo mật
├─ IMPLEMENTATION_PLAN.md             # milestone + trạng thái + nhật ký
├─ CODEBASE.md                        # file này
├─ README.md
├─ Taskfile.yml                       # infra:up|down|ps, dev, gen, lint, test:unit, test:integration, seed, load, e2e, e2e:screens
├─ .env.example
├─ .gitignore  .editorconfig
│
├─ .codex/                            # cấu hình Codex cho repo — chỉ người dùng sửa (AGENTS.md 1.1, quy tắc 9)
│  ├─ config.toml                     # sandbox workspace-write, approval on-request, không mạng
│  └─ rules/
│     └─ ticketbox.rules              # lệnh chạy ngoài sandbox không cần duyệt (nhóm B1) / bị cấm
│
├─ api/
│  └─ openapi.yaml                    # contract REST cho client (spec-first)
│
├─ proto/                             # contract nội bộ của core nóng
│  ├─ buf.yaml  buf.gen.yaml
│  └─ ticketbox/
│     ├─ queue/v1/queue.proto
│     ├─ inventory/v1/inventory.proto
│     └─ checkin/v1/checkin.proto
│
├─ scripts/
│  ├─ redis/                          # Lua dùng chung cho Java và Go
│  │  ├─ hold.lua
│  │  ├─ release.lua
│  │  ├─ queue_admit.lua
│  │  └─ ratelimit.lua                # token bucket nguyên tử cho nhiều khoá
│  └─ dev/                            # gen-keys.sh, progress.sh, otel-agent.sh, management-address.sh
│
├─ docs/
│  ├─ adr/
│  │  ├─ ADR-001-modular-monolith-and-go-extraction.md
│  │  ├─ ADR-012-hybrid-vps-aws-deployment.md   # VPS on-prem + AWS, GitOps
│  │  └─ ADR-013-k3s-oidc.md         # STS Web Identity trên VPS
│  ├─ deployment/                     # thiết kế triển khai VPS + AWS — nguồn chính cho Phase D
│  │  ├─ README.md                    # mục lục và nguyên tắc
│  │  ├─ ARCHITECTURE.md              # sơ đồ, vai trò VPS/AWS, chi tiết thành phần, khác biệt môi trường
│  │  ├─ CICD.md                      # luồng GitOps, workflow, IAM OIDC, secret, migration, rollback
│  │  ├─ ROADMAP.md                   # milestone D1–D9, quyết định đã chốt, tên host, ngân sách, lịch dự kiến
│  │  ├─ D1-RUNBOOK.md                # bootstrap, chuyển state và kiểm tra OIDC
│  │  ├─ D1-REPORT.md                 # kết quả D1
│  │  ├─ D2-RUNBOOK.md                # 
│  │  ├─ D2-REPORT.md                 # kết quả D2
│  │  └─ SAA-C03-NOTES.md             # ghi chú phụ: đối chiếu lab với miền thi SAA-C03
│  ├─ postmortems/                    # mỗi lỗi đáng kể một bản ghi ngắn; README.md có mục lục và mẫu
│  ├─ design/
│  │  ├─ UI_SPEC.md                   # đặc tả UI đã duyệt (bản CR-002) — nguồn chính
│  │  ├─ stitch/                      # bản xuất Stitch, chỉ để tham chiếu, không chép code
│  │  │  ├─ DESIGN.md                 # token chi tiết: màu (sáng/tối), chữ, bo góc, bóng đổ
│  │  │  ├─ tailwind.config.js
│  │  │  └─ components/*.html         # badge, button, card, chip, stepper
│  │  └─ screens/                     # 01-trang-chu.png … 08-checkin.png
│  └─ loadtest/
│     └─ baseline.md                  # kết quả k6 Phase 4, dùng so sánh Phase 6
│
├─ apps/                              # Frontend (pnpm workspace)
│  ├─ web/                            # Next.js: buyer + organizer + admin
│  └─ checkin/                        # PWA quét QR
│
├─ packages/                          # TS dùng chung (pnpm workspace)
│  ├─ api-client/                     # [gen] client sinh từ api/openapi.yaml
│  ├─ ui/                             # component dùng chung theo UI_SPEC mục 2
│  └─ config/                         # eslint, tsconfig, tailwind preset + design tokens (nguồn duy nhất của màu, chữ)
│
├─ backend/                           # Gradle multi-project (Kotlin DSL)
│  ├─ settings.gradle.kts
│  ├─ build.gradle.kts                # cấu hình chung: Java 21, Spotless, test
│  ├─ gradle/libs.versions.toml       # version catalog
│  ├─ app/                            # Spring Boot main + wiring
│  ├─ platform/                       # hạ tầng dùng chung (security, lỗi, redis, jobrunr, otel)
│  ├─ contracts/                      # [gen] interface từ openapi + message từ proto
│  ├─ modules/                        # CORE NÓNG — mỗi thư mục là 1 subproject
│  │  ├─ queue/
│  │  ├─ inventory/
│  │  └─ checkin/
│  ├─ core/                           # phần CRUD — 1 subproject, chia package Modulith
│  ├─ mock-payment/                   # cổng thanh toán giả (app Spring nhỏ, chạy riêng)
│  └─ architecture-tests/             # ArchUnit + ApplicationModules.verify()
│
├─ services/                          # [P6] bản Go của core nóng
│  ├─ go.work
│  ├─ queue-go/
│  ├─ inventory-go/
│  └─ checkin-go/
│
├─ deploy/                            # [D] cấu hình triển khai Kubernetes — Argo CD đọc thư mục này
│  ├─ charts/ticketbox/               # Helm chart: backend, web, checkin, mock-payment, job migration Flyway
│  ├─ charts/ticketbox-deps/          # D3b StatefulSet, PVC, NetworkPolicy và Job MinIO
│  ├─ envs/
│  │  ├─ staging/                     # values-staging.yaml, image-tags.example.yaml, secrets/{kustomization,ksops,secrets.enc}.yaml
│  │  └─ prod/                        # values.yaml (tag chỉ đổi qua promote.yml) — EKS
│  └─ argocd/                         # Argo CD Application/AppProject cho từng cluster
│
├─ infra/
│  ├─ terraform/                      # [D] hạ tầng AWS — chỉ tạo tài nguyên AWS qua đây
│  │  ├─ bootstrap/                   # bucket state, OIDC provider GitHub, role gha-ecr-push/tf-plan/tf-apply, Budgets (D1)
│  │  ├─ staging/                     # D3a S3 discovery, OIDC, role VPS và DNS lab
│  │  ├─ network/                     # VPC 2 AZ, subnet, NAT, VPC endpoint, Flow Logs, VPN gateway (D4, D7)
│  │  ├─ data/                        # RDS, ElastiCache (tuỳ chọn), S3, SES, SQS/SNS, SSM Parameter Store (D5, D8)
│  │  ├─ ecs/                         # ECS Fargate — đường triển khai prod rẻ, mặc định (D6)
│  │  ├─ eks/                         # cluster, node group, add-on, IRSA/Pod Identity — chỉ bật theo buổi (D6)
│  │  ├─ edge/                        # Route 53, ACM, CloudFront, WAF (D6)
│  │  └─ modules/                     # module Terraform dùng chung giữa các stack
│  ├─ vps/                            # [D] script dựng VPS: k3s, Argo CD, strongSwan, backup Postgres lên S3 (D3, D7)
│  ├─ docker-compose.yml              # postgres, redis, mailpit, meilisearch, minio
│  ├─ docker-compose.observability.yml# collector, prometheus, loki, tempo, grafana
│  ├─ observability/                 # cấu hình Collector, Prometheus, Loki, Tempo và probe
│  ├─ grafana/provisioning/           # datasource và cấu hình nạp dashboard
│  ├─ docker-compose.kafka.yml        # [V2] redpanda
│  ├─ caddy/Caddyfile
│  ├─ grafana/dashboards/ticketbox.json
│  └─ k6/
│     ├─ spike.js
│     ├─ booking.js
│     ├─ webhook-storm.js
│     └─ chaos-redis.js
│
├─ e2e/                               # Playwright: F1 mua vé, F2 hết hạn hold, F4 check-in
│  └─ visual/                         # chụp màn hình 1280px/375px để so với docs/design/screens (task e2e:screens)
│
├─ package.json  pnpm-workspace.yaml  turbo.json
└─ .github/workflows/
   ├─ backend.yml                     # gradle test + architecture-tests
   ├─ contracts.yml                   # buf lint, buf breaking, task gen không tạo diff
   ├─ deploy-lint.yml                 # lint nền tảng, cache theo OS, CPU và manifest
   ├─ frontend.yml                    # lint, typecheck, build
   ├─ e2e.yml
   ├─ images.yml                      # [D] build multi-arch, Trivy, push ECR (OIDC), gọi promote-staging sau push
   ├─ gitops-sync.yml                 # D3c · sync gitops/staging từ push deploy hoặc Images
   ├─ smoke.yml                       # D3c · GET staging sau workflow hoặc chạy tay
   ├─ promote.yml                     # [D] environment production có duyệt, ghi cùng tag vào deploy/envs/prod
   ├─ aws-oidc-check.yml              # D1 kiểm tra OIDC thủ công trên main
   ├─ terraform.yml                   # [D] PR: fmt/validate/tflint/checkov/plan; merge: apply sau duyệt
   └─ lab-destroy.yml                 # [D] huỷ tài nguyên AWS tính tiền theo giờ (bấm tay hoặc lịch đêm)
```

---

## 2. Backend chi tiết

### 2.1 `backend/app` — điểm khởi động

```text
app/
├─ build.gradle.kts                   # phụ thuộc: platform, core, modules:*
└─ src/main/
   ├─ java/vn/ticketbox/App.java      # @SpringBootApplication, @Modulithic
   ├─ java/vn/ticketbox/PrometheusInfoMetrics.java # xuất hai gauge metadata theo kiểu Info
   └─ resources/
      ├─ application.yml              # cấu hình chung, chọn adapter core nóng
      ├─ application-dev.yml
      └─ application-loadtest.yml
```

```yaml
# application.yml (trích)
spring.threads.virtual.enabled: true
ticketbox:
  queue:     { mode: inprocess }      # Phase 6: grpc
  inventory: { mode: inprocess, grpc-target: inventory-go:9090 }
  checkin:   { mode: inprocess }
  hold-ttl: 10m
  queue-admit-rate: 200               # người/giây
```

### 2.2 `backend/platform` — hạ tầng dùng chung

```text
platform/src/main/java/vn/ticketbox/platform/
├─ security/      # JwtIssuer, JwksController, SecurityConfig, QueueTokenVerifier
├─ error/         # ProblemDetailsAdvice (RFC 9457), BusinessException, ErrorCode
├─ idempotency/   # IdempotencyFilter (header Idempotency-Key, lưu Redis)
├─ redis/         # RedisConfig, LuaScriptLoader (đọc scripts/redis/*.lua)
├─ ratelimit/     # Redis Lua token bucket + Turnstile verifier
├─ jobs/          # cấu hình JobRunr
├─ crypto/        # Ed25519Signer (QR), KeyProvider
├─ observability/ # cấu hình Micrometer/OTel, che PII trong log
└─ id/            # UuidV7
```

### 2.3 `backend/contracts` — code sinh `[gen]`

```text
contracts/
├─ build.gradle.kts                   # openapi-generator (spring, interfaceOnly) + protobuf plugin
└─ build/generated/                   # không commit; sinh bởi task gen
   ├─ openapi/vn/ticketbox/api/...    # interface controller + DTO REST
   └─ sources/proto/main/{java,grpc}/ticketbox/{queue,inventory,checkin}/v1/...  # message + gRPC stub
```

### 2.4 `backend/modules/<core>` — core nóng (ví dụ Inventory)

```text
modules/inventory/
├─ build.gradle.kts                   # phụ thuộc: platform, contracts. KHÔNG phụ thuộc core
└─ src/
   ├─ main/java/vn/ticketbox/inventory/
   │  ├─ api/                         # PUBLIC — duy nhất package module khác được thấy
   │  │  ├─ InventoryPort.java
   │  │  ├─ InventoryEvents.java      # HoldConfirmed, HoldReleased
   │  │  ├─ SoldOutException.java
   │  │  └─ HoldExpiredException.java
   │  ├─ adapter/
   │  │  ├─ inprocess/InProcessInventoryAdapter.java
   │  │  ├─ grpc/GrpcInventoryAdapter.java          # [P6]
   │  │  └─ web/HoldController.java                 # implement interface [gen]
   │  └─ internal/                    # ẨN
   │     ├─ HoldService.java          # Lua → jOOQ guard → hẹn JobRunr
   │     ├─ HoldRepository.java       # jOOQ, chỉ schema inventory
   │     ├─ TicketTypeRepository.java
   │     ├─ InventoryScripts.java     # hold.lua, release.lua
   │     ├─ ReleaseHoldJob.java       # JobRunr
   │     └─ RedisReconcileJob.java    # đồng bộ Redis từ DB mỗi phút
   ├─ main/resources/db/migration/inventory/
   │  ├─ V1__ticket_types.sql
   │  └─ V2__holds.sql
   └─ integrationTest/java/vn/ticketbox/inventory/   # Testcontainers, cần Docker
      ├─ HoldConcurrencyIT.java       # 500 virtual thread tranh 50 vé
      ├─ E1_lastTickets_noOversellIT.java
      ├─ E2_redisLost_dbGuardHoldsIT.java
      ├─ E5_doubleSubmit_sameHoldIT.java
      └─ E6_limitExceededIT.java
```

`modules/queue` theo cùng khuôn core nóng với `api/QueuePort`, adapter in-process/web và `internal/QueueService`, `QueueAdmitScheduler`. Trạng thái phòng chờ nằm trong Redis, dùng các script `scripts/redis/queue_*.lua`. Cấu trúc check-in hiện tại:

```text
modules/checkin/
├─ src/main/java/vn/ticketbox/checkin/
│  ├─ api/                    # CheckinPort, CheckinException
│  ├─ adapter/inprocess/      # InProcessCheckinAdapter
│  └─ internal/               # CheckinService, truy vấn jOOQ
├─ src/main/resources/db/migration/checkin/
│  ├─ V1__initialize_schema.sql
│  └─ V2__checkin.sql
└─ src/test/                  # Guard tie-break và thời gian quét
```

Kiểm tra E8, E9, đồng thời và luồng mua vé–check-in nằm trong
`app/src/integrationTest`.

```java
// modules/inventory/api/InventoryPort.java
package vn.ticketbox.inventory.api;

import ticketbox.inventory.v1.*;   // message sinh từ proto

public interface InventoryPort {
    HoldResponse hold(HoldRequest request);                  // ném SoldOutException
    ReleaseResponse release(ReleaseRequest request);         // idempotent
    ConfirmResponse confirm(ConfirmRequest request);         // idempotent
    AvailabilityResponse getAvailability(AvailabilityRequest request);
}
```

### 2.5 `backend/core` — phần CRUD (Spring Modulith)

```text
core/src/main/java/vn/ticketbox/
├─ catalog/
│  ├─ EventService.java  EventController.java           # public
│  ├─ CatalogEvents.java                                 # EventPublished
│  └─ internal/  (EventEntity, ShowtimeEntity, VenueEntity, repo JPA, SearchIndexer)
├─ auth/
│  ├─ OtpController.java  AuthService.java
│  └─ internal/  (UserEntity, OtpStore → Redis)
├─ ordering/
│  ├─ OrderService.java  OrderController.java
│  ├─ OrderEvents.java                                   # OrderCreated, OrderPaid, OrderConfirmed
│  ├─ PaymentEvents.java                                 # contract sự kiện Payment phát cho Ordering
│  └─ internal/  (OrderEntity, OrderItemEntity, OrderStateMachine, OrderPaidListener)
├─ payment/
│  ├─ PaymentWebhookController.java                     # xác thực raw body
│  └─ PaymentService.java                                # lưu webhook, phát sự kiện
├─ ticketing/
│  ├─ TicketService.java  MyTicketsController.java
│  └─ internal/  (TicketCode, OrderConfirmedListener, CheckinRegistrationListener)
├─ organizer/
│  ├─ OrganizerService.java  OrgEventController.java  OrgCheckinController.java
│  └─ internal/  (OrganizerEntity, OrganizerMemberEntity, OrgAccessGuard)
├─ admin/
│  ├─ AdminController.java
│  └─ internal/  (AuditLogEntity)
└─ notification/
   └─ internal/  (EmailSender, templates, listener cho OtpRequested/TicketsIssued)

core/src/main/resources/db/migration/app/  V1__users.sql  V2__events.sql  V3__orders.sql ...
```

### 2.6 `backend/architecture-tests`

```text
architecture-tests/src/test/java/vn/ticketbox/arch/
├─ ModulithStructureTest.java        # ApplicationModules.of(App.class).verify()
├─ HotModulesIsolationTest.java      # cấm import *.internal.* của queue/inventory/checkin
├─ NoJpaInHotModulesTest.java        # cấm jakarta.persistence trong modules/*
└─ NoCrossSchemaAccessTest.java      # cấm jOOQ table của schema khác
```

### 2.7 Luồng phụ thuộc

```text
app ──► core ─────────► modules/*/api ◄── modules/*/internal
 │       │                    ▲
 └───────┴────► platform ─────┴────► contracts [gen]
```

- `core` chỉ thấy `modules/*/api`, không bao giờ thấy `internal`.
- `modules/*` không phụ thuộc `core`. Muốn báo ngược thì phát domain event.
- `contracts` không chứa logic. `platform` không chứa nghiệp vụ.

---

## 3. Frontend chi tiết

### 3.1 `apps/web` — Next.js App Router

```text
apps/web/
├─ next.config.ts  tailwind.config.ts  package.json
└─ src/
   ├─ app/
   │  ├─ (buyer)/
   │  │  ├─ page.tsx                         # trang chủ theo danh mục
   │  │  ├─ search/page.tsx
   │  │  ├─ events/[slug]/page.tsx           # ISR
   │  │  ├─ queue/[showtimeId]/page.tsx      # phòng chờ ảo
   │  │  ├─ checkout/[holdId]/page.tsx       # đồng hồ đếm ngược, tạo đơn
   │  │  ├─ orders/[id]/result/page.tsx      # poll trạng thái đơn
   │  │  └─ me/tickets/page.tsx              # vé của tôi + QR
   │  ├─ (auth)/login/page.tsx
   │  ├─ (organizer)/org/
   │  │  ├─ events/page.tsx  events/new/page.tsx  events/[id]/page.tsx
   │  │  └─ showtimes/[id]/stats/page.tsx
   │  ├─ (admin)/admin/
   │  │  ├─ organizers/page.tsx
   │  │  └─ events/page.tsx
   │  └─ api/auth/[...]/route.ts             # [V2] Google OAuth → đổi JWT backend
   ├─ features/                              # theo nghiệp vụ: hook + component
   │  ├─ catalog/  queue/  checkout/  tickets/
   │  ├─ organizer/  admin/  auth/
   ├─ lib/
   │  ├─ api.ts                              # bọc packages/api-client + TanStack Query
   │  ├─ auth.ts                             # lưu/refresh token
   │  └─ problem.ts                          # map mã lỗi RFC 9457 → thông báo tiếng Việt
   └─ components/                            # layout, header, footer
```

### 3.2 `apps/checkin` — PWA

```text
apps/checkin/src/
├─ app/
│  ├─ login/page.tsx
│  ├─ showtimes/page.tsx                     # chọn suất, tải manifest
│  └─ scan/[showtimeId]/page.tsx             # camera + kết quả
├─ lib/
│  ├─ db.ts                                  # IndexedDB: manifest, scans, publicKey
│  ├─ verify.ts                              # xác thực JWS Ed25519 offline
│  └─ sync.ts                                # đồng bộ theo lô khi có mạng
└─ public/manifest.webmanifest  sw.js
```

---

## 4. Service Go `[P6]`

Mỗi service có cùng khuôn (ví dụ `inventory-go`):

```text
services/inventory-go/
├─ go.mod
├─ sqlc.yaml                          # đọc migration của schema inventory
├─ cmd/server/main.go                 # chạy cả Gin (HTTP) và gRPC server
├─ db/queries/inventory.sql           # SQL guard chép từ jOOQ
├─ internal/
│  ├─ gen/                            # [gen] sqlc + protoc-gen-go + oapi-codegen
│  ├─ hold/service.go                 # logic giống HoldService.java
│  ├─ grpcserver/server.go            # implement InventoryService
│  ├─ httpserver/routes.go            # Gin: /holds, /showtimes/{id}/availability
│  ├─ redisx/scripts.go               # nạp ../../scripts/redis/*.lua
│  └─ auth/jwks.go                    # verify JWT bằng JWKS của Spring
└─ internal/hold/service_test.go      # cùng kịch bản 500 goroutine tranh 50 vé, chạy -race
```

---

## 5. File cấu hình chính

| File | Nội dung |
|---|---|
| `Taskfile.yml` | `infra:up/down/ps` (docker compose), `obs:up/down/smoke` (observability), `dev` (infra:up + bootRun + next dev), `gen` (buf generate + openapi-generator + openapi-typescript), `lint`, `test:unit` (không cần Docker), `test:integration` (Testcontainers), `test`, `seed`, `load` |
| `.env.example` | `DB_URL`, `REDIS_URL`, `JWT_PRIVATE_KEY_PATH`, `QR_SIGNING_KEY_PATH`, `GOOGLE_CLIENT_ID`, `TURNSTILE_SECRET`, `MOCK_PAYMENT_SECRET`, `MEILI_MASTER_KEY`, `S3_*`, `SMTP_*`, `GRAFANA_ADMIN_PASSWORD`, `TICKETBOX_OTEL_ENABLED`, `TICKETBOX_MANAGEMENT_ADDRESS`, `OTEL_EXPORTER_OTLP_ENDPOINT` |
| `backend/gradle/libs.versions.toml` | Spring Boot, Spring Modulith, jOOQ, Flyway, JobRunr, protobuf, grpc, Testcontainers, ArchUnit |
| `buf.yaml` | lint và breaking check cho `proto/`. Java sinh local bằng plugin Gradle |
| `pnpm-workspace.yaml` | `apps/*`, `packages/*` |
| `infra/docker-compose.yml` | postgres:16, redis:7, mailpit, meilisearch, minio |
| `infra/docker-compose.observability.yml` | Collector, Prometheus, Loki, Tempo, Grafana và cổng loopback |
| `infra/grafana/dashboards/ticketbox.json` | Dashboard AC13, biến suất diễn và cửa sổ đo |
| `.codex/config.toml` | Sandbox của Codex: `workspace-write`, `on-request`, `network_access = false` |
| `.codex/rules/ticketbox.rules` | Nhóm B1 (`gen`, `lint`, `test:unit`, `smoke`, `infra:ps`) chạy không cần duyệt; cấm `git commit/push/reset/rebase` và lệnh Docker xoá dữ liệu |
| `deploy/envs/staging/values-staging.yaml` | Host, repo image, port và tài nguyên. Tag thật ở `deploy/envs/staging/image-tags.yaml` chỉ trên `gitops/staging`. |
| `scripts/dev/{stg-secrets,sync-staging,test-sync-staging}.sh`, `scripts/dev/check-staging-secrets.py`, `.sops.yaml` | Khởi tạo SOPS, đồng bộ nhánh môi trường, kiểm tra dữ liệu mã hoá và rsync. |
| `deploy/envs/prod/` | D6 ghi tag qua `promote.yml` trên `gitops/prod` sau khi duyệt. |
| `infra/terraform/<stack>/` `[D]` | Mỗi stack có `backend.tf` (state S3), `variables.tf`, `outputs.tf`; khoá AWS không bao giờ nằm trong repo (CI dùng OIDC) |

---

## 6. Quy ước

| Hạng mục | Quy ước |
|---|---|
| Package Java | `vn.ticketbox.<module>`; core nóng: `api` / `adapter` / `internal` |
| Proto | package `ticketbox.<core>.v1`; thay đổi phá vỡ → `v2`, không sửa `v1` |
| Schema DB | `app`, `queue`, `inventory`, `checkin`; migration nằm cùng module sở hữu schema |
| Tên test | theo mã edge case `SPEC.md`: `E3_duplicateWebhook_issuesTicketsOnce` |
| Mã lỗi API | `snake_case` ổn định: `sold_out`, `hold_expired`, `limit_exceeded`, `queue_token_invalid` |
| Branch | theo milestone: `m2.1-inventory-hold` |
| Commit | Conventional Commits: `feat(inventory): ...`, `test(checkin): ...` |
| Code sinh | không commit `build/generated`; `packages/api-client` commit nhưng không sửa tay |

---

## 7. Đối chiếu codebase với milestone

| Milestone | Thư mục / file được tạo |
|---|---|
| M0.1 | `infra/`, `Taskfile.yml`, `.env.example`, `README.md` |
| M0.2 | `backend/{app,platform,core,modules/*}` khung, Flyway theo schema |
| M0.3 | `api/openapi.yaml`, `proto/`, `backend/contracts`, `packages/api-client` |
| M0.4 | `backend/architecture-tests`, `.github/workflows/` |
| M0.5 | `apps/web`, `packages/ui`, `packages/config` |
| M1.x | `core/{auth,catalog,organizer,admin}`, trang buyer/org/admin |
| M2.x | `modules/inventory`, `core/{ordering,payment,ticketing,notification}`, `mock-payment`, `scripts/redis/hold.lua` |
| M2.8–M2.11 (CR-002) | Không tạo thư mục cấp cao mới. Sửa `packages/config`, `packages/ui`, `apps/web/src/{app,components,features}`; thêm `e2e/visual/` và task `e2e:screens` (M2.8) |
| M3.x | `modules/checkin`, `apps/checkin` |
| M4.x | `modules/queue`, `platform/ratelimit`, `infra/docker-compose.observability.yml`, `infra/k6`, `docs/loadtest/baseline.md` |
| M6.x | `services/*-go`, `adapter/grpc/*` trong từng core nóng |
| D1 | `infra/terraform/bootstrap/` (main, storage, iam, variables, outputs, .terraform.lock.hcl, backend.tf, backend.hcl.example, terraform.tfvars.example), `.tflint.hcl`, `.github/workflows/aws-oidc-check.yml`, `docs/deployment/D1-RUNBOOK.md` |
| D2 | `Dockerfile`, `Dockerfile.dockerignore` và liên kết `.dockerignore` cạnh mỗi app (`backend/app`, `backend/mock-payment`, `apps/web`, `apps/checkin`), `.github/workflows/{images,app-changes}.yml`, `scripts/dev/{run-image,hadolint}.sh`, `docs/deployment/D2-RUNBOOK.md` |
| D3a | `infra/terraform/staging/`, `infra/vps/{10-harden,20-k3s,30-platform}.sh`, `infra/vps/platform/`, `scripts/dev/platform-deps.{py,json}`, `docs/deployment/D3-RUNBOOK.md` |
| D3c | `.github/workflows/{images,gitops-sync,smoke}.yml`, `scripts/dev/{ci-sync,smoke}-staging.sh`, `apps/web/src/features/catalog/catalog-api{,.test}.ts`, `docs/deployment/D3-REPORT.md` |
| D3b/c | `deploy/charts/{ticketbox,ticketbox-deps}/`, `deploy/envs/staging/`, `deploy/argocd/`, `infra/vps/`, `.github/workflows/smoke.yml` |
| D4 | `infra/terraform/network/`, `infra/terraform/modules/`, `.github/workflows/terraform.yml`, `.github/workflows/lab-destroy.yml` |
| D5 | `infra/terraform/data/` |
| D6 | `infra/terraform/ecs/`, `infra/terraform/eks/`, `infra/terraform/edge/`, `deploy/envs/prod/`, `.github/workflows/promote.yml` |
| D7–D9 | Bổ sung trong các stack Terraform và `infra/vps/` đã có; không tạo thư mục cấp cao mới |

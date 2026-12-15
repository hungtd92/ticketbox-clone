# AGENTS.md — Quy tắc cho AI agent

> File luật của dự án Ticketbox Clone. Áp dụng cho mọi AI coding agent (Codex, Claude Code…).
> `CLAUDE.md` chỉ import file này. **Chỉ sửa quy tắc ở đây.**

## 0. Trước khi làm bất kỳ task nào

1. Đọc `IMPLEMENTATION_PLAN.md`, xác định **milestone đang làm** (`[~]`, hoặc `[ ]` đầu tiên).
2. Đọc phần liên quan trong `SPEC.md` (chức năng, edge case, acceptance criteria) và `ARCHITECTURE.md`. Trước khi tạo file mới, tra vị trí đúng trong `CODEBASE.md`.
   Milestone Phase D (D1–D9): đọc thêm `docs/deployment/` (README, ARCHITECTURE, CICD, ROADMAP) và ADR-012, đồng thời mục 2.1 và 6 của file này.
   Milestone có giao diện: đọc thêm `docs/design/UI_SPEC.md` (token, component, đặc tả màn), xem ảnh trong `docs/design/screens/`, và tham khảo `docs/design/stitch/DESIGN.md` (giá trị chi tiết: cỡ chữ, line-height, bóng đổ). Mâu thuẫn thì theo thứ tự `SPEC.md` > `UI_SPEC.md` > `DESIGN.md` > ảnh.
3. Chỉ làm đúng phạm vi milestone đó. **Không** làm trước milestone sau, **không** thêm tính năng ngoài `SPEC.md`.
4. Gặp điều không rõ, mâu thuẫn giữa các tài liệu, hoặc cần vượt phạm vi → dừng lại, ghi vào "Câu hỏi mở" trong `IMPLEMENTATION_PLAN.md`, báo cho người dùng.

## 1. Lệnh thường dùng

```bash
# Nhóm A — chạy TRONG sandbox (không cần mạng, Docker, hay socket nội bộ)
task progress           # xem tiến độ milestone
task lint:fe            # eslint + tsc (frontend)
task test:fe            # vitest (frontend)
buf lint                # lint proto

# Nhóm B1 — chạy NGOÀI sandbox, KHÔNG cần duyệt (cho phép trong .codex/rules/ticketbox.rules)
task gen                # sinh code từ api/openapi.yaml và proto/ (Gradle --offline + pnpm)
task lint               # toàn bộ lint, gồm Gradle (spotless) + lint:fe + buf lint
task test:unit          # unit test BE (Gradle) + test:fe, KHÔNG dùng Testcontainers
task smoke              # gọi các endpoint local (health, ...) để kiểm tra nhanh
task infra:ps           # trạng thái container

# Nhóm B2 — chạy ngoài sandbox, PHẢI XIN DUYỆT (xem mục 1.1)
task deps               # tải dependency: Gradle, pnpm, Go, buf plugin → vào .cache/
task test:integration   # test dùng Testcontainers (cần Docker)
task test               # = test:unit + test:integration
task infra:up           # docker compose up -d (postgres, redis, mailpit, minio, ...)
task infra:down         # docker compose down
task obs:up             # khởi động Collector, Prometheus, Loki, Tempo, Grafana
task obs:down           # dừng stack observability, giữ dữ liệu
task obs:smoke          # kiểm tra Prometheus target và readiness của Grafana, Tempo, Loki
task dev                # infra:up + backend + web
task seed               # seed dữ liệu mẫu (cần Postgres)
task load:reset         # tạo lại ticketbox_load và FLUSHDB Redis DB 1
task load:prepare       # migrate và seed ticketbox_load, ký token buyer
task load:up            # backend và mock-payment profile loadtest
task load               # chạy k6 theo SCENARIO và PROFILE
task load:chaos         # chạy booking và restart Redis (MODE=flush chỉ xoá Redis DB 1)
task load:verify        # kiểm tra bất biến loadtest và đếm user DB dev
task e2e                # Playwright luồng mua vé trên môi trường dev (M2.6)
task e2e:screens        # Playwright chụp màn hình các route ở 1280px và 375px vào test-results/screens/ (M2.8)
pnpm exec playwright install   # tải trình duyệt cho E2E, một lần (M2.6)

# Phase D — có từ milestone tạo ra task đó (xem docs/deployment/ROADMAP.md)
# Nhóm A (trong sandbox, không mạng, không AWS):
task tf:fmt             # terraform fmt -check -recursive infra/terraform
task deploy:lint        # helm lint + helm template + kubeconform (schema đã cache trong .cache/) cho deploy/
# Nhóm B1 (ngoài sandbox, không cần duyệt — chỉ khi người dùng đã thêm vào .codex/rules):
task tf:validate        # terraform validate + tflint + checkov cho mọi stack (cần đã init, không gọi AWS)
# Nhóm B2 (phải xin duyệt):
task tf:init STACK=<stack>   # terraform init (tải provider vào .cache/terraform)
task tf:plan STACK=<stack>   # terraform plan -lock=false với AWS_PROFILE=vehub-readonly (chỉ đọc)
task images:build            # docker buildx build các image cục bộ (không push)
```

**Nhóm C — chỉ người dùng chạy, agent không bao giờ chạy hay xin chạy:** `terraform apply`, `terraform destroy`, `terraform import`, `terraform state ...`, mọi lệnh `aws` có ghi/xoá, `kubectl` vào cluster stg/prod, `ssh`/`scp` tới VPS, chạy script trong `infra/vps/` trên VPS, `argocd ...`, `sops` giải mã. Agent chỉ viết code/cấu hình và in sẵn lệnh để người dùng chạy.

Lệnh nhóm A và B1 được chạy bất cứ lúc nào cần, không phải hỏi. Lệnh nhóm B2 luôn phải xin duyệt.

## 1.1 Sandbox

Dự án chạy Codex ở chế độ `--sandbox workspace-write --ask-for-approval on-request`. Sandbox **không có mạng** (kể cả `localhost`) và **chỉ cho ghi trong repo**. Vì vậy các lỗi sau là **đúng thiết kế**, không phải lỗi cần sửa:

- Docker socket bị chặn (`operation not permitted`).
- Gradle bị chặn khi mở socket nội bộ (client ↔ daemon ↔ worker chạy test). Vì vậy lệnh Gradle thuộc nhóm B1 hoặc B2, không chạy trong sandbox.
- Không tải được dependency, không gọi được API đang chạy local, không gọi được dịch vụ ngoài.

**Quy tắc:**

1. **Không tìm cách vượt sandbox.** Không đổi cấu hình sandbox, không bật `network_access`, không dùng `danger-full-access`, không đi đường vòng (TCP socket, `sudo`, đổi quyền file, script bọc lệnh, `--offline` giả để né lỗi).
2. **Nhóm B1 chạy thẳng; chỉ xin duyệt các lệnh trong nhóm B2 ở mục 1**, mỗi lần một lệnh, đúng nguyên văn. Được thêm tham số lọc test (ví dụ `task test:unit -- --tests '*Hold*'`). Ngoài ra chỉ được xin `docker compose -f infra/<file>.yml ps | logs <service>` để xem trạng thái/log.
   Lệnh khác (`docker run/exec/rm`, `docker volume rm`, `docker system prune`, `curl` ra ngoài, cài phần mềm hệ thống…) **không được xin**. Nếu thật sự cần, ghi vào "Câu hỏi mở" và hỏi người dùng.
3. **Khi xin duyệt, ghi rõ lý do** bằng một câu, ví dụ: "Chạy `task test:integration` để kiểm tra AC6 của M2.1".
4. **Nếu bị từ chối hoặc chưa được duyệt:** không thử lại bằng cách khác. Dừng lại, báo người dùng lệnh cần chạy, ghi vào "Nhật ký" rằng phần kiểm tra còn chờ (ví dụ `M2.1 · chờ chạy task test:integration`). Milestone giữ `[~]`.
5. **Thứ tự kiểm tra:** chạy nhóm A trước (`task lint:fe`, `task test:fe`, `buf lint`); khi đã sạch thì chạy `task lint`, rồi `task test:unit` (nhóm B1, không cần hỏi); cuối cùng mới xin `task test:integration`. Không chạy lại một lệnh đã pass nếu code không đổi.
6. **Phân loại test:** test dùng Testcontainers đặt trong source set `integrationTest` (Gradle) và có hậu tố `IT` (ví dụ `HoldConcurrencyIT`); unit test không được phụ thuộc Docker.
7. **Cache nằm trong repo**, để chạy được với quyền ghi của sandbox và tải một lần dùng nhiều lần:
   - `GRADLE_USER_HOME=.cache/gradle`
   - pnpm `store-dir=.cache/pnpm` (trong `.npmrc`)
   - `GOMODCACHE=.cache/go/mod`, `GOCACHE=.cache/go/build` (Phase 6)

   Khai báo trong `Taskfile.yml` (khối `env:`) và `.env.example`; thư mục `.cache/` nằm trong `.gitignore`. Thêm dependency mới → xin chạy `task deps` trước khi build.
8. **Git:** agent **không** `git commit`, `git push`, `git reset`, `git rebase` hay tạo branch (các lệnh này bị chặn trong `.codex/rules/ticketbox.rules`). Khi xong milestone, in sẵn câu lệnh commit gợi ý (xem mục 5) để người dùng tự review và chạy.
9. **AWS và hạ tầng thật:** agent không có và không được tìm cách lấy thông tin đăng nhập AWS, kubeconfig, SSH key, khoá age. Lệnh nhóm B2 `task tf:plan` dùng profile chỉ đọc `vehub-readonly` do người dùng cấu hình; nếu profile chưa đăng nhập (`aws sso login`), dừng và báo người dùng, không thử profile khác.
10. **Không sửa cấu hình của agent:** không tạo, sửa hay xoá file trong `.codex/` (`config.toml`, `rules/`), kể cả để thêm lệnh vào nhóm B1. Muốn thay đổi thì ghi vào "Câu hỏi mở" để người dùng quyết định.

## 2. Quy tắc kiến trúc

1. **Core nóng** (`backend/modules/queue`, `backend/modules/inventory`, `backend/modules/checkin`) tuân thủ 7 quy tắc ở `ARCHITECTURE.md` mục 4. Module khác chỉ được phụ thuộc vào package `api` của chúng, **không bao giờ** vào `internal`.
2. **Contract trước, code sau:** sửa `api/openapi.yaml` hoặc `proto/` → `task gen` → rồi mới implement. Không sửa tay `backend/contracts` và `packages/api-client`. Không tạo thay đổi phá vỡ proto (`buf breaking` phải pass).
3. Mọi thay đổi số lượng vé phải đi qua `InventoryPort`. **Cấm** truy cập schema `inventory` từ module khác.
4. Core nóng chỉ dùng **jOOQ** và file Lua trong `scripts/redis/`. Không JPA, không viết Lua inline trong Java.
5. Phần CRUD trong `backend/core` dùng JPA được, nhưng mỗi package Spring Modulith chỉ gọi nhau qua service public hoặc domain event. Test `ApplicationModules.of(App.class).verify()` phải pass.
6. Side effect (email, phát hành vé, analytics, đồng bộ search) chỉ đi qua domain event + `@ApplicationModuleListener`; việc hẹn giờ dùng JobRunr. **Không** gọi trực tiếp trong transaction.
7. Không dùng chung transaction giữa các module. Không thêm foreign key giữa các schema. Khi thao tác ở module này cần ghi nhận sang module khác (audit log, thống kê, đồng bộ tìm kiếm…), module sở hữu dữ liệu phát domain event trong transaction của chính nó (được Event Publication Registry lưu cùng transaction), và module kia ghi nhận bằng `@ApplicationModuleListener` idempotent (khoá theo id của event). Không xin ngoại lệ cho quy tắc này.
8. **Seed dữ liệu dev:** milestone tạo bảng mới thì thêm seed cho bảng đó theo cơ chế của M0.6: file `R__seed_<schema>.sql` trong module sở hữu schema (thư mục `db/seed/<schema>`), UUID cố định, `INSERT ... ON CONFLICT DO NOTHING`, chỉ nạp ở profile `dev`. Seed tham chiếu dữ liệu của module khác chỉ bằng UUID cố định đã seed, không join hay ghi sang schema khác.

## 2.1 Quy tắc hạ tầng (Phase D)

1. **Nguồn sự thật:** tài nguyên AWS chỉ tạo/sửa qua Terraform trong `infra/terraform/<stack>/`; cấu hình Kubernetes chỉ qua `deploy/` (Argo CD đồng bộ). Thao tác tay trên Console chỉ được ghi thành hướng dẫn cho người dùng (ví dụ MFA, Identity Center), và phải ghi lại trong tài liệu milestone.
2. **Không bí mật trong repo:** không commit `*.tfstate`, `*.tfvars` (chỉ commit `*.tfvars.example`), `.terraform/`, kubeconfig, khoá age, file giải mã SOPS, IP VPS, email cá nhân, Account ID thật trong ví dụ. Secret ứng dụng: SSM Parameter Store (prod) hoặc SOPS + age (stg).
3. **Terraform:** ghim phiên bản Terraform và provider, commit `.terraform.lock.hcl`; state remote trên S3 (stack `bootstrap` khởi tạo bằng state local rồi chuyển lên S3); mọi tài nguyên có tag `project=vehub`, `env=<stg|prod|shared>`, `stack=<stack>`; chỉ dùng region `ap-southeast-1` (và `us-east-1` cho ACM của CloudFront, dịch vụ toàn cục).
4. **Chi phí (ngân sách 15 USD/tháng):** mặc định cấu hình "lab nhẹ" trong `docs/deployment/ROADMAP.md`; thành phần đắt (NAT Gateway, RDS Multi-AZ, ElastiCache, VPC endpoint interface, EKS, GuardDuty, Config) phải nằm sau biến bật/tắt, mặc định tắt. Mỗi stack phải `terraform destroy` sạch được (trừ `bootstrap`). Milestone thêm tài nguyên tính giờ phải ghi ước tính chi phí/giờ vào ROADMAP.
5. **IAM:** least privilege, không gắn `AdministratorAccess` hay `"Action": "*"` cho role của CI hoặc ứng dụng; trust policy OIDC giới hạn đúng repo và nhánh/environment; pod dùng IRSA/Pod Identity, không dùng access key tĩnh.
6. **DNS:** chỉ tạo bản ghi trong zone `lab.lukeiscoder.com` (Route 53). Không tạo, sửa hay đề xuất thay đổi bản ghi của domain gốc `lukeiscoder.com` (blog, DNS ở Mắt Bão).
7. **Kubernetes:** mọi container có `requests`/`limits`, `readinessProbe`, `livenessProbe`, chạy user không root; image tham chiếu tag `sha-<7>` hoặc digest, không dùng `latest`; tag `deploy/envs/prod` chỉ đổi qua `promote.yml`.
8. **CI:** GitHub Actions vào AWS bằng OIDC, không lưu access key trong GitHub Secrets; action bên thứ ba ghim theo phiên bản; workflow chỉnh sửa hạ tầng (`terraform.yml` apply, `lab-destroy.yml`) chạy trong environment có người duyệt.

## 3. Quy tắc code

- Java 21, Spring Boot 3. Dùng `record` cho DTO nội bộ; DTO của port dùng message sinh từ proto.
- Mọi endpoint `POST` ghi dữ liệu nhận header `Idempotency-Key`; mọi thao tác ghi của core nóng idempotent theo `requestId`.
- Lỗi nghiệp vụ là exception riêng của module, map sang RFC 9457 trong `platform` với trường `code` ổn định (`sold_out`, `hold_expired`, `limit_exceeded`, `queue_token_invalid`...).
- Tiền là `long` (VND), thời gian là `Instant` / `timestamptz`, ID là UUIDv7.
- Không log email/số điện thoại đầy đủ, token, OTP, khoá bí mật.
- Secrets chỉ qua biến môi trường; cập nhật `.env.example` khi thêm biến mới.
- FE: TypeScript strict, gọi API **chỉ** qua `packages/api-client`, server state dùng TanStack Query.
- UI theo `docs/design/UI_SPEC.md`: màu, chữ, khoảng cách chỉ lấy từ design tokens trong `packages/config` (không viết mã màu hex trong component); component dùng chung đặt trong `packages/ui`. File trong `docs/design/stitch/` (`DESIGN.md`, `tailwind.config.js`, `components/*.html`) là bản xuất tham chiếu, **không** chép nguyên file cấu hình hay HTML của nó vào code; icon dùng Material Symbols tự host, không tải từ CDN.

## 4. Quy tắc test

- Viết test **trước hoặc cùng lúc** với code.
- Mọi thao tác ghi liên quan tới tồn kho, đơn hàng, thanh toán, check-in phải có **test đồng thời** chạy với Testcontainers (Postgres + Redis thật). Mẫu: N virtual thread tranh K vé → đúng K thành công, không âm kho.
- Mỗi edge case trong `SPEC.md` mục 5 thuộc milestone đang làm phải có test tương ứng, đặt tên test theo mã (ví dụ `E3_duplicateWebhook_issuesTicketsOnce`).
- Không mock Postgres/Redis trong test của core nóng.
- Test dùng Testcontainers nằm trong source set `integrationTest` và có hậu tố `IT` (ví dụ `E3_duplicateWebhook_issuesTicketsOnceIT`). Chi tiết ở mục 1.1, quy tắc 6.

## 5. Định nghĩa "xong" cho một milestone

- [ ] Mọi mục trong milestone đã làm, mục "Kiểm tra" đạt.
- [ ] `task lint`, `task test:unit` (nhóm B1) và (nếu milestone có test `IT`) `task test:integration` (nhóm B2, qua bước xin duyệt ở mục 1.1) pass **trên code cuối cùng của milestone**. Sửa code sau lần chạy thì phải chạy lại.
- [ ] `task gen` không tạo diff.
- [ ] Nhật ký ghi rõ cách đã kiểm tra, ví dụ: `M2.1 · lint + test:unit pass (B1); test:integration pass (B2, đã duyệt)`.
- [ ] Không thêm tính năng ngoài phạm vi milestone.
- [ ] Cập nhật `IMPLEMENTATION_PLAN.md`: đánh dấu `[x]`, thêm một dòng vào "Nhật ký".
- [ ] Nếu có quyết định kiến trúc mới: thêm file ADR ngắn trong `docs/adr/` (ADR-001 ghi quyết định dùng Spring modular monolith và kế hoạch tách core nóng sang Go).
- [ ] Nếu đã sửa một lỗi phát hiện qua test, CI, load test hoặc chạy thử (không phải lỗi trong lúc đang viết milestone):
    thêm `docs/postmortems/PM-<số tiếp theo>-<mô-tả>.md` theo mẫu trong `docs/postmortems/README.md` và cập nhật mục lục.
    Lỗi đang sửa dở thì để trạng thái `Đang sửa`.
- [ ] Milestone Phase D: `task tf:fmt`, `task tf:validate`, `task deploy:lint` (nếu có `deploy/`) pass; nếu có thay đổi Terraform thì đính kèm tóm tắt `task tf:plan` (số tài nguyên thêm/sửa/xoá, không dán giá trị nhạy cảm) và in sẵn lệnh `terraform apply`/`destroy` cho người dùng; ghi ước tính chi phí nếu thêm tài nguyên tính giờ.
- [ ] **Không tự commit.** In ra lệnh commit gợi ý theo Conventional Commits để người dùng chạy, ví dụ:
  ```bash
  git add -A && git commit -m "feat(inventory): M2.1 hold with redis lua and db guard"
  ```

## 6. Những điều KHÔNG làm

- Không tự đổi tech stack, không thêm thư viện lớn mà không ghi ADR.
- Không tách microservice trước Phase 6. Không tách repo (codebase là một monorepo, xem `CODEBASE.md`).
- Không tạo thư mục cấp cao mới hoặc đặt file sai vị trí so với `CODEBASE.md`.
- Không sửa file sinh tự động.
- Không xoá hoặc làm yếu test có sẵn để CI xanh.
- Không làm các mục trong "Ngoài phạm vi" của `SPEC.md`.
- Không chạy hay xin chạy lệnh nhóm C (mục 1): apply/destroy/import Terraform, `aws` có ghi, `kubectl` vào cluster thật, `ssh` tới VPS.
- Không tạo tài nguyên AWS ngoài Terraform, ngoài region cho phép, hoặc bật mặc định thành phần đắt tiền.
- Không đụng tới DNS của domain gốc `lukeiscoder.com`.

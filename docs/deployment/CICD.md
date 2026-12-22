# CI/CD

## 1. Luồng GitOps

```mermaid
flowchart TB
  PR["Pull request"] --> CI["CI kiểm tra<br/>test, scan, terraform plan"] --> M["Merge main"]
  M --> B["Build và push<br/>image lên ECR"] --> T["Bump tag staging<br/>commit vào deploy/"]
  T --> AS["Argo CD staging<br/>sync lên k3s VPS"] --> S["Smoke test<br/>E2E trên staging"]
  S --> A["Duyệt thủ công<br/>GitHub Environment"] --> AP["Argo CD prod<br/>sync lên EKS"]
```

- GitHub Actions **không gọi vào cluster**; chỉ build image và ghi tag vào `deploy/`. Argo CD trong mỗi cluster tự kéo.
- Image build **một lần**; promote staging → prod chỉ đổi tag trỏ tới **cùng digest**.
- Rollback = `git revert` commit đổi tag.

## 2. Workflow

| Workflow | Chạy khi | Làm gì | Quyền AWS |
|---|---|---|---|
| `backend`, `frontend`, `contracts`, `e2e` (đang có) | PR, `main` | Lint, test, contract, E2E | Không |
| `images.yml` | PR và push `main` đổi đầu vào build | Build 4 image (amd64 + arm64), Trivy (chặn CRITICAL), push ECR tag `sha-<7>`, từ D3 mới ghi tag vào `deploy/envs/staging` | `gha-ecr-push` |
| `smoke.yml` | Sau `images.yml` | Đợi staging trả đúng SHA trong header `X-App-Version` ở `/healthz`, chạy Playwright F1 trên URL staging | Không |
| `promote.yml` | Smoke xanh hoặc bấm tay | Environment `production` có người duyệt → ghi cùng tag vào `deploy/envs/prod` | Không (chỉ git) |
| `terraform.yml` | PR / merge đổi `infra/terraform` | PR: fmt, validate, tflint, checkov, `plan` + comment. Merge: `apply` sau duyệt | `gha-tf-plan`, `gha-tf-apply` |
| `lab-destroy.yml` | Bấm tay hoặc lịch mỗi đêm | Huỷ EKS, RDS, ElastiCache, NAT, ALB; giữ state, ECR, S3 | `gha-tf-apply` |

Commit đổi tag của bot không được kích hoạt lại `images.yml` (lọc theo `paths`).

## 3. IAM role cho GitHub Actions (OIDC)

| Role | Quyền | Trust (claim `sub`) |
|---|---|---|
| `gha-ecr-push` | Push vào đúng 4 repo ECR của dự án | `<prefix>:ref:refs/heads/main` |
| `gha-tf-plan` | ReadOnly + đọc state | `<prefix>:pull_request` hoặc `<prefix>:ref:refs/heads/main` |
| `gha-tf-apply` | Tạo/sửa hạ tầng trong phạm vi dự án | `<prefix>:environment:production` |

`<prefix>` là `github_sub_prefix` lấy từ [API GitHub](D1-RUNBOOK.md), gồm cả ID chủ sở hữu và ID repo. Không lưu access key AWS trong GitHub Secrets.

## 4. Triển khai trong cluster

- **Argo CD mỗi cluster một bản** (pull), `selfHeal` + `prune`. Prod tự sync khi git đổi, nhưng git prod chỉ đổi sau khi được duyệt.
- **Migration DB (prod):** Flyway chạy thành Job (hook `PreSync` của Argo CD) trước rollout. Migration tương thích ngược theo kiểu expand/contract.
- **Secret:** EKS dùng External Secrets Operator đọc Secrets Manager qua IRSA/Pod Identity. Staging dùng SOPS + age (file mã hoá trong `deploy/envs/staging`).
- **Kéo image:** EKS dùng node role. k3s chạy Job lúc bootstrap và CronJob mỗi 6 giờ. SA vehub-stg/ecr-refresher dùng projected token STS để nhận role vps-ecr-pull, cập nhật Secret ecr-pull cho bốn repo. Argo CD đọc GitHub public qua HTTPS, không cần deploy key.
- **Health:** readiness/liveness dùng `/healthz` và `/actuator/health` (management port 8090 không mở ra ngoài).

## 5. Rollback và sự cố

| Tình huống | Cách xử lý |
|---|---|
| Bản mới lỗi ở staging | Không promote; sửa và merge bản mới |
| Bản mới lỗi ở prod | `git revert` commit đổi tag trong `deploy/envs/prod` → Argo CD sync bản cũ |
| Migration lỗi | Không rollback schema tự động; migration expand/contract cho phép chạy bản app cũ trên schema mới |
| Argo CD lệch trạng thái | `selfHeal` đưa về git; không sửa cluster bằng tay |

## D2 · Build và phát hành

`app-changes.yml` so sánh merge base với HEAD của PR. Với PR chỉ đổi `docs/`, `infra/`, `deploy/` hoặc `aws-oidc-check.yml`, các job backend, frontend và purchase vẫn chạy bước thông báo. Push giữ bộ lọc hiện có. Workflow image dùng danh sách đầu vào riêng, gồm cả contract, Lua và package dùng chung.

1. Mọi PR đều tạo bốn check inspect. Nếu không đổi đầu vào image, mỗi lượt chỉ in thông báo. Khi có thay đổi, mỗi app có một job inspect build linux/amd64 và load cục bộ. Trivy chặn CRITICAL đã có bản vá. Artifact CycloneDX và digest amd64 nằm trong run kể cả khi scan phát hiện lỗi. Chưa quét arm64.
2. Khi cả bốn job đạt, chỉ push main mới có job lấy OIDC bằng `AWS_ECR_PUSH_ROLE_ARN` và đăng nhập ECR Singapore. `DescribeImages` trả digest thì giữ tag cũ. Chỉ `ImageNotFoundException` mới cho phép push.
3. Buildx dùng lại cache GHA theo app và kiến trúc, cùng SHA và thời gian commit cho hai lượt build. Java biên dịch native trên BUILDPLATFORM, chỉ sao chép layer sang JRE đích. Node chạy QEMU cho arm64 để pnpm chọn đúng binary SWC/sharp trên cùng runner amd64. Đổi lại, build arm64 chậm hơn. Tắt attestations provenance và SBOM trên index. Summary của push ghi digest index để promote nguyên bản qua các môi trường. Bước build multi-arch có thể build lại amd64 nếu mất cache.
4. Hai app Next standalone dùng `src/proxy.ts` đọc `API_BASE_URL` khi có request. Giữ nguyên `/api/v1/*`, bỏ tiền tố `/api` cho các route khác. Catalog SSR dùng cùng biến server. Root layout của web và checkin render động và chỉ truyền `WEB_TURNSTILE_MODE`, `WEB_TURNSTILE_SITE_KEY` qua React context, thay cách nhúng cấu hình khi build. Secret chỉ ở backend. URL script Cloudflare và font Google cố định, độc lập môi trường. Mount /tmp ghi được cho cache.

Xem [runbook D2](D2-RUNBOOK.md) để kiểm tra bản build và xử lý tag bất biến.

### D2 · Phạm vi proxy và IP client

Ở staging và production, ingress chuyển trực tiếp `/api` cùng các đường dẫn con và `/.well-known/jwks.json` tới backend. Giữ nguyên `/api/v1/*` và JWKS. Riêng `/api/healthz` của web cần ánh xạ sang `/healthz` ở backend. Đường dẫn `/healthz` của từng app vẫn dùng để kiểm tra SHA. Proxy Next mặc định tắt trong production. Catalog SSR vẫn cần địa chỉ nội bộ backend.

Khi không có ingress, Next dev tự bật proxy. `images:run` và server checkin của Playwright đặt `LOCAL_API_PROXY=true`. Đặt `false` để tắt. External rewrite giữ các dòng Set-Cookie riêng biệt và chuyển X-Forwarded-For, X-Forwarded-Proto, X-Forwarded-Host. Next có thể giữ giá trị For và Proto do client cung cấp. Chỉ dùng proxy này trong môi trường local. Hai app đặt `compress: false` vì nén tại Next đã làm chậm chunk SSE đầu tiên. Ingress có thể nén trang web nhưng cần tránh nén và buffering SSE. Queue hiện poll mỗi 3 giây. Test `task e2e -- proxy.spec.ts` dùng checkin standalone và upstream HTTP tạm để kiểm tra cookie, header và nhận event trước EOF. Đây là kiểm tra truyền chunk, không đảm bảo kết nối nhàn rỗi vượt timeout upstream của Next.

Backend giữ `server.forward-headers-strategy: none`. ClientIpResolver chỉ xét X-Forwarded-For nếu địa chỉ peer thuộc `TICKETBOX_RATELIMIT_TRUSTED_PROXIES` (mặc định 127.0.0.1 và ::1). Resolver duyệt từ phải qua trái, chọn IP đầu tiên ngoài danh sách và dùng lại IP peer nếu gặp hop không hợp lệ. IP container Next hoặc ingress chưa được tin cậy sẽ khiến nhiều client dùng chung hạn mức. D3 cần xác minh peer thực tế, cấu hình IP tin cậy và kiểm tra ingress xử lý header do client gửi.

CI E2E đặt `WEB_TURNSTILE_MODE=fake` và `TICKETBOX_TURNSTILE_MODE=fake` ở cấp job trước khi khởi động server.

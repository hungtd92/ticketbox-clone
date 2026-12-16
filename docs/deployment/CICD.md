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
| `images.yml` | Push `main` có đổi code app | Build 4 image (amd64 + arm64), Trivy (chặn CRITICAL), push ECR tag `sha-<7>`, commit đổi tag vào `deploy/envs/staging` | `gha-ecr-push` |
| `smoke.yml` | Sau `images.yml` | Đợi staging trả đúng SHA ở `/healthz`, chạy Playwright F1 trên URL staging | Không |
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
- **Kéo image:** EKS dùng node role. k3s dùng CronJob làm mới token ECR bằng IAM user chỉ đọc.
- **Health:** readiness/liveness dùng `/healthz` và `/actuator/health` (management port 8090 không mở ra ngoài).

## 5. Rollback và sự cố

| Tình huống | Cách xử lý |
|---|---|
| Bản mới lỗi ở staging | Không promote; sửa và merge bản mới |
| Bản mới lỗi ở prod | `git revert` commit đổi tag trong `deploy/envs/prod` → Argo CD sync bản cũ |
| Migration lỗi | Không rollback schema tự động; migration expand/contract cho phép chạy bản app cũ trên schema mới |
| Argo CD lệch trạng thái | `selfHeal` đưa về git; không sửa cluster bằng tay |

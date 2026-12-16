# D1 — AWS bootstrap: báo cáo hoàn thành

| | |
|---|---|
| Milestone | D1 · Tài khoản AWS và Terraform bootstrap |
| Thời gian | 15/12/2026 – 16/12/2026 |
| Trạng thái | Hoàn tất |
| PR | `d1-aws-bootstrap`, `fix/d1-oidc-immutable-sub` |
| Liên quan | [ROADMAP](ROADMAP.md) · [CICD](CICD.md) · [D1-RUNBOOK](D1-RUNBOOK.md) · [ADR-012](../adr/ADR-012-hybrid-vps-aws-deployment.md) · [PM-011](../postmortems/) |

Tài liệu này ghi lại những gì đã làm, các sự cố gặp phải và bằng chứng hoàn thành. Không chứa Account ID, ARN, Zone ID, email hay giá trị tfvars.

## 1. Chuẩn bị tài khoản (người dùng làm tay)

- Bật MFA cho root; sau đó không dùng root cho công việc hằng ngày.
- Bật IAM Identity Center (Single-Region, ap-southeast-1). Tạo user, hai permission set `AdministratorAccess` và `ReadOnlyAccess`, gán cả hai cho tài khoản.
- Tạo profile SSO trên máy (`~/.aws/config`, không nằm trong repo), dùng chung session `vehub`:

  | Profile | Role | Ai dùng |
  |---|---|---|
  | `vehub-admin` | AdministratorAccess | Người dùng: apply, migrate state (nhóm C) |
  | `vehub-readonly` | ReadOnlyAccess | Agent: `task tf:plan` |

- Hosted zone `lab.lukeiscoder.com` đã tạo trên Route 53; Mắt Bão ủy quyền bằng 4 bản ghi NS host `lab`. Apex `lukeiscoder.com` giữ nguyên.

## 2. Code đã thêm

### Taskfile và công cụ

| Task | Nhóm | Việc |
|---|---|---|
| `tf:fmt` | A | `terraform fmt -check -recursive infra/terraform` |
| `tf:validate` | B1 | validate + tflint + checkov cho stack đã init |
| `tf:init STACK=` | B2 | init stack |
| `tf:plan STACK=` | B2 | plan bằng `AWS_PROFILE=vehub-readonly`, `-lock=false` |

Thêm `.tflint.hcl` (ruleset aws ghim phiên bản) và `.gitignore` cho `*.tfstate*`, `*.tfvars` (trừ `.example`), `.terraform/`, `backend.hcl`, `kubeconfig*`, `*.agekey`, `*.dec.yaml`.

### Stack `infra/terraform/bootstrap/`

| Thành phần | Chi tiết |
|---|---|
| S3 state bucket | `vehub-tfstate-<random_id>` (không chứa Account ID); versioning, SSE-S3, block public access, BucketOwnerEnforced, chỉ TLS, xoá phiên bản cũ sau 30 ngày |
| Backend | `backend.tf` commit (key, region, `use_lockfile`, `encrypt`); tên bucket trong `backend.hcl` (ignore). Chỉ admin chạy stack này, không đưa vào CI |
| GitHub OIDC | Provider `token.actions.githubusercontent.com`, audience `sts.amazonaws.com` |
| `gha-ecr-push` | Push/pull 4 repo ECR. Trust: `<prefix>:ref:refs/heads/main` |
| `gha-tf-plan` | ReadOnlyAccess + đọc state. Trust: `<prefix>:pull_request`, `<prefix>:ref:refs/heads/main` |
| `gha-tf-apply` | PowerUserAccess + IAM giới hạn (xem dưới). Trust: `<prefix>:environment:production` |
| `vehub-boundary` | Mức trần cho mọi role workload (xem dưới) |
| ECR | `vehub/backend`, `vehub/mock-payment`, `vehub/web`, `vehub/checkin`; scan on push, tag IMMUTABLE, giữ 20 image có tag, xoá image không tag sau 1 ngày |
| Budgets | 15 USD/tháng; ACTUAL 5/10/15 USD, FORECASTED 15 USD |
| CloudTrail | Theo biến `create_trail` |
| Route 53 | `import` zone lab, `prevent_destroy`; output `name_servers` |

`<prefix>` = biến `github_sub_prefix`, dạng immutable `repo:<owner>@<owner_id>/<repo>@<repo_id>` (xem PM-011).

**Quyền IAM của `gha-tf-apply`** (ngoài PowerUserAccess), mọi tài nguyên trong path `/vehub/`:
- `CreateRole`, `PutRolePermissionsBoundary`, `PutRolePolicy`, `DeleteRolePolicy`, `AttachRolePolicy`, `DetachRolePolicy`: chỉ khi gắn `vehub-boundary`.
- `UpdateRole`, `UpdateAssumeRolePolicy`, `TagRole`, `UntagRole`, `DeleteRole`: statement riêng, không condition.
- Quản lý managed policy và instance profile trong `/vehub/`; `PassRole` theo path (TODO D4: thêm `iam:PassedToService`).
- Service-linked role: chỉ cho ecs, elasticloadbalancing, autoscaling, rds, elasticache, eks, eks-nodegroup; cấm xoá.
- Deny: mọi thao tác IAM lên `vehub-boundary` và role `gha-*`; gỡ permissions boundary; gắn boundary như policy cấp quyền.

**`vehub-boundary`**:
- Allow: các dịch vụ dự án dùng ở D2–D9 (EC2, ELB, ECS, EKS, ECR, RDS, ElastiCache, S3, SQS/SNS, SSM, KMS, CloudFront, ACM, WAF, CloudWatch, Lambda…); Route 53 chỉ ghi trong zone lab.
- Deny: IAM user và access key; bucket state; region ngoài ap-southeast-1/us-east-1; ở us-east-1 chỉ cho ACM, CloudFront, WAFv2, Route 53, IAM, STS, Budgets/CE, CloudWatch.
- 6 ngoại lệ Checkov (CKV_AWS_286–290, 355) chỉ áp cho boundary, có lý do trong `iam.tf`.

### Khác

- `.github/workflows/aws-oidc-check.yml` (workflow_dispatch, assume `gha-tf-plan`, chạy `sts get-caller-identity`).
- `D1-RUNBOOK.md`, PM-011, cập nhật `CODEBASE.md`, `CICD.md`, TODO D4 trong `ROADMAP.md`.

## 3. Apply (người dùng, nhóm C)

1. Tạm tắt `backend.tf`, `terraform init` với state local.
2. `plan -out` → kiểm tra **1 import, 27 add, 1 change, 0 destroy** → `apply`.
3. Bật lại `backend.tf`, tạo `backend.hcl`, `init -migrate-state`; `plan` báo *No changes*. State local cất ra ngoài repo.
4. GitHub Variables `AWS_PLAN_ROLE_ARN`, `AWS_ECR_PUSH_ROLE_ARN`, `AWS_TF_APPLY_ROLE_ARN` (lấy bằng `terraform output -json role_arns | jq`).
5. GitHub Environment `production`: required reviewer, chỉ nhánh `main`.
6. Sau sửa PM-011: plan **0 add, 3 change, 0 destroy** (chỉ `assume_role_policy`) → apply.

## 4. Sự cố và cách xử lý

| # | Sự cố | Nguyên nhân | Xử lý |
|---|---|---|---|
| 1 | Plan có 1 change trên hosted zone | default_tags và `force_destroy` mặc định | Chấp nhận; không dùng `ignore_changes` |
| 2 | Review IAM `gha-tf-apply` | Thiếu instance profile; Deny service-linked role làm hỏng ECS/RDS/EKS lần đầu; có action không hỗ trợ condition key boundary | Tách statement, allowlist service-linked role, thêm instance profile |
| 3 | us-east-1 mở rộng hơn thiết kế | Region guard chỉ chặn ngoài 2 region | Thêm Deny riêng cho us-east-1 |
| 4 | `backend.tf` bị ignore | CI/máy mới sẽ plan trên state rỗng | Commit `backend.tf`, bucket qua `backend.hcl` |
| 5 | `tf:plan` lỗi SSO | Token SSO hết hạn sau ~8 giờ | `aws sso login --sso-session vehub` |
| 6 | `terraform output -raw` lỗi | `role_arns` là map | `-json` + `jq` |
| 7 | `dig NS` trả `REFUSED` | Resolver nội bộ từ chối | Hỏi qua `@1.1.1.1`: khớp |
| 8 | OIDC `Not authorized to perform sts:AssumeRoleWithWebIdentity` (PM-011) | Repo dùng sub immutable (`owner@id/repo@id`), trust policy dùng dạng tên | Biến `github_sub_prefix` lấy từ `gh api …/actions/oidc/customization/sub` |

## 5. Bằng chứng hoàn thành

| # | Kiểm tra | Lệnh | Kết quả |
|---|---|---|---|
| 1 | Format, lint, bảo mật IaC | `task tf:fmt`, `task tf:validate` | ✅ tflint sạch; checkov 49 pass, 6 skip có lý do |
| 2 | Plan đúng phạm vi | `task tf:plan STACK=bootstrap` | ✅ không tạo zone mới, 0 destroy |
| 3 | State trên S3 | `terraform plan` sau migrate | ✅ No changes |
| 4 | DNS ủy quyền | `dig NS lab.lukeiscoder.com @1.1.1.1 +short` | ✅ khớp `name_servers` và Mắt Bão |
| 5 | Biến GitHub | `gh variable list` | ✅ đủ 3 role |
| 6 | OIDC hoạt động | `gh workflow run aws-oidc-check.yml --ref main` | ✅ run #2 success, assume `gha-tf-plan` |
| 7 | Không lộ bí mật | `git status`, `git check-ignore` | ✅ không có tfvars, tfstate, backend.hcl, tfplan |
| 8 | Tiến độ | `scripts/dev/progress.sh` | ✅ D1 `[x]`, tiếp theo D2 |

## 6. Việc còn lại

- [ ] Kích hoạt cost allocation tag `project` (Billing → Cost allocation tags) khi tag xuất hiện (~24 giờ).
- [ ] Xoá backup state local ngoài repo sau vài ngày khi state S3 ổn định.
- [ ] e2e F3 (giữ vị trí hàng đợi khi tải lại) chập chờn: xử lý ở nhánh fix riêng; D2 thêm lọc paths cho PR chỉ đổi hạ tầng.
- [ ] D3: k3s kéo image ECR không dùng IAM user (boundary chặn IAM user) — chọn IAM Roles Anywhere hoặc phương án tương đương.
- [ ] D4: thêm `iam:PassedToService` cho `PassRole` của `gha-tf-apply`.

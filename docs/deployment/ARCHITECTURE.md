# Kiến trúc triển khai

## 1. Sơ đồ tổng thể

```mermaid
flowchart LR
  GH["GitHub<br/>Repo + Actions (OIDC)"]
  EDGE["Route 53 · CloudFront · WAF"]

  subgraph VPS["VPS · on-prem giả lập"]
    K3S["k3s staging<br/>Argo CD, app"]
    GRAF["Grafana stack<br/>Giám sát chung"]
    PGV["Postgres<br/>Nguồn DR, DMS"]
    VPN["VPN (strongSwan)"]
  end

  subgraph AWS["AWS · ap-southeast-1"]
    subgraph VPC["VPC · 2 AZ"]
      PUB["Public subnet<br/>ALB, NAT Gateway"]
      APP["Private · app<br/>EKS + Argo CD"]
      DATA["Private · data<br/>RDS, ElastiCache"]
    end
    ECR["ECR"]
    S3["S3"]
    SES["SES"]
    MSG["SQS · SNS"]
    SEC["Secrets Manager"]
  end

  GH -->|"build, push image"| ECR
  GH -->|"Argo CD kéo cấu hình"| K3S
  GH -->|"Argo CD kéo cấu hình"| APP
  EDGE --> PUB --> APP --> DATA
  APP --> S3 & SES & MSG & SEC
  VPN <-.->|"Site-to-Site VPN"| VPC
```

Đường nét đứt là Site-to-Site VPN: strongSwan trên VPS ↔ Virtual Private Gateway của VPC.

## 2. Vai trò từng nơi

| Nơi | Vai trò | Luôn bật? |
|---|---|---|
| VPS | Staging/demo (k3s), Grafana stack, Postgres nguồn cho bài DR/DMS, đầu VPN, backup lên S3 | Có |
| AWS | Môi trường "production" để học: VPC, EKS, RDS, ElastiCache, S3, SES, SQS/SNS, edge | Không, bật khi học (Terraform) |
| GitHub | Code, CI, phê duyệt promote, nguồn cấu hình cho Argo CD | Có |
| Mắt Bão | Đăng ký domain, DNS của `lukeiscoder.com` (blog), 4 bản ghi NS giao `lab` cho Route 53 | Có |
| Cloudflare | Chỉ dùng Turnstile (từ M4.2) | Có |

## 3. Chi tiết thành phần

### 3.1 Edge
- **Route 53:** hosted zone **`lab.lukeiscoder.com`** (được giao từ DNS Mắt Bão bằng 4 bản ghi NS; domain gốc và blog không đổi). Zone nằm trong stack `bootstrap/`, không bị `lab-destroy` huỷ. Bản ghi stg trỏ IP VPS; bản ghi prod là alias tới CloudFront. Bài DR: failover có health check, chính → prod trên AWS, phụ → stg trên VPS.
- **ACM:** chứng chỉ cho CloudFront **phải ở `us-east-1`**; chứng chỉ cho ALB ở `ap-southeast-1`; xác thực qua DNS trong zone `lab`.
- **Staging trên VPS:** cert-manager xin chứng chỉ Let's Encrypt wildcard `*.lab.lukeiscoder.com` qua Route 53 (DNS-01, role vps-cert-manager qua STS chỉ được sửa zone `lab`).
- **CloudFront:** hai origin — ALB cho `/api` và trang động (không cache), S3 cho ảnh qua **OAC** (bucket không public).
- **WAF:** AWS Managed Rules + rule giới hạn theo IP, chặn sớm trước rate limit của ứng dụng (ADR-009, ADR-011).

### 3.2 Mạng (VPC `10.20.0.0/16`, 2 AZ)
- Mỗi AZ: public `/24`, private-app `/20`, private-data `/24`; Internet Gateway.
- **NAT:** mặc định **NAT instance `t4g.nano`** (ngân sách 15 USD); NAT Gateway chỉ dựng trong buổi demo (một cái chấp nhận rủi ro một AZ, bản HA mỗi AZ một cái). Ghi rõ đánh đổi.
- **VPC endpoint:** S3 (gateway, miễn phí) luôn bật; ECR api/dkr, STS (interface, tính giờ) chỉ trong buổi demo.
- Security group nối tầng: ALB → app → data, mỗi tầng chỉ nhận từ tầng trước. Bật VPC Flow Logs.

### 3.3 Tính toán (EKS)
- Managed node group 2 AZ, trộn on-demand + **Spot**, ưu tiên **Graviton (arm64)** → image build multi-arch.
- Add-on: VPC CNI, CoreDNS, EBS CSI, AWS Load Balancer Controller, ExternalDNS, External Secrets Operator, metrics-server, Karpenter (hoặc Cluster Autoscaler), Argo CD.
- Quyền cho pod qua **IRSA hoặc EKS Pod Identity**: backend ghi S3, gửi SES, gửi/nhận SQS, đọc secret của mình. Không dùng key tĩnh.
- HPA, PodDisruptionBudget, topology spread trải pod ra 2 AZ.
- Học **ECS Fargate một buổi trước EKS** (đề thi hỏi ECS nhiều, dựng nhanh, rẻ).

### 3.4 Dữ liệu
- **RDS PostgreSQL** (Single-AZ `db.t4g.micro` mặc định, **Multi-AZ** trong buổi demo failover): mã hoá KMS, backup tự động + PITR, subnet private; read replica tuỳ chọn. Các schema `app`, `queue`, `inventory`, `checkin` giữ nguyên (Flyway).
- **ElastiCache (Valkey/Redis)** (chỉ trong buổi demo; mặc định Redis chạy trong pod): replication group Multi-AZ, automatic failover, TLS + AUTH. Chạy lại IT để xác nhận `hold.lua`, `queue_admit.lua`, `ratelimit.lua` tương thích. Cấu hình phòng chờ đã lưu bền ở DB (PM-008) nên chịu được mất dữ liệu cache.
- **Meilisearch:** StatefulSet trên EKS + EBS (OpenSearch quá đắt cho mục đích học).

### 3.5 Lưu trữ và thông điệp
- **S3:** bucket ảnh (private, versioning, OAC), bucket backup (lifecycle → Glacier, Object Lock tuỳ chọn), bucket state Terraform.
- **SES:** xác minh domain, DKIM/SPF/DMARC, xin ra khỏi sandbox; configuration set đẩy bounce/complaint sang SNS. Thay Mailpit (code đã dùng SMTP).
- **SNS/SQS:** `TicketsIssued` → SNS → SQS worker gửi email, có DLQ (tương ứng `@Externalized`, M5.6).
- **Lambda:** tạo thumbnail khi ảnh tải lên S3.

### 3.6 Bảo mật và vận hành
- **SSM Parameter Store SecureString** cho secret (miễn phí); Secrets Manager chỉ dùng khi học rotation. KMS dùng khoá AWS quản lý; CMK chỉ tạo khi học key policy.
- CloudWatch Container Insights; Grafana trên VPS thêm datasource CloudWatch.
- CloudTrail (trail quản lý mặc định); GuardDuty, AWS Config bật theo buổi D9; **Budgets** 5/10/15 USD từ ngày đầu.

### 3.7 Phía VPS
- [ADR-013](../adr/ADR-013-k3s-oidc.md) dùng k3s ký token, S3 công bố discovery/JWKS. IAM khớp aud STS và từng SA. ecr-refresher chỉ cập nhật ecr-pull trong vehub-stg.
- Traefik giữ IP nguồn với Local, middleware compress loại SSE. Argo CD đọc GitHub public qua HTTPS, quản trị qua tunnel. [Runbook](D3-RUNBOOK.md).
- **OVHcloud VPS-3**, 6 vCPU / 12 GB / 100 GB, Singapore, Ubuntu 24.04 LTS.
- k3s, Argo CD (tối giản), Postgres/Redis/Meilisearch bản staging, Grafana stack bản nhẹ (giữ dữ liệu 3 ngày). Mọi pod có `requests`/`limits`; backend `-XX:MaxRAMPercentage=60`; swap 2–4 GB.
- Grafana không công khai: SSH tunnel hoặc VPN.
- strongSwan làm đầu VPN; backup Postgres hằng đêm lên S3 bằng IAM user chỉ ghi prefix backup.

#### D3b · Ứng dụng staging

Ba Application đọc một revision của `gitops/staging` theo [ADR-014](../adr/ADR-014-staging-branch.md).
Trong `vehub-stg`, NetworkPolicy mặc định chặn ingress. Traefik ở kube-system
được vào cổng ứng dụng và MinIO. Web và checkin gọi backend qua Service cho SSR.
Mock-payment nhận trình duyệt chuyển hướng, sau đó gửi webhook về backend.
Chỉ backend truy cập SMTP, Redis và Meilisearch. PostgreSQL nhận backend và
Job migration. MinIO nhận thêm backend và Job cấu hình bucket. Năm StatefulSet
có PVC local-path (29 Gi yêu cầu). Chỉ dùng cho staging một node.

| Host dưới `lab.lukeiscoder.com` | Đường dẫn và đích |
|---|---|
| vehub-stg | `/api`, JWKS `/.well-known/jwks.json` → backend, GET/HEAD `/event-covers/` → MinIO, còn lại → web |
| vehub-checkin-stg | `/api` → backend, còn lại → checkin |
| vehub-pay-stg | mock-payment |

Cả ba dùng TLS `lab-wildcard-tls` và compress loại SSE. Hai host có API viết lại
`/api/healthz` thành `/healthz`. Port quản trị 8090 chỉ dùng trong pod cho probe.
Traefik giữ IP nguồn qua Local, không tin forwarded header từ Internet.
Backend không tự xử lý forwarded headers của Spring. Resolver chỉ tin hop thuộc
CIDR pod cấu hình ở staging, duyệt X-Forwarded-For từ phải qua trái.

V12 giữ tên cột `app.events.cover_url`, lưu key thay vì URL. Ảnh mới có key
`event-covers/<UUID>.<ext>`. Dev dựng đường dẫn từ endpoint, bucket và key.
V12 bỏ phần endpoint và bucket của URL path-style cũ, giữ nguyên UUID của object
đã có. Staging đặt `S3_PUBLIC_BASE_URL` của web và API bằng URL HTTPS của host
web. Traefik thêm prefix bucket `/covers`, loại Cookie và Authorization.
Policy anonymous chỉ cho `s3:GetObject` trên `covers/event-covers/*`.
Không cấp ListBucket hay ghi. D5 dùng cùng biến với tên miền prod, behavior
CloudFront `/event-covers/*` đến S3 private qua OAC, giữ nguyên key.

#### MinIO trên staging

[PM-017](../postmortems/PM-017-minio-images.md) ghi lý do chuyển từ Quay sang Chainguard.

Compose và chart dùng cùng hai OCI index của Chainguard, ghim theo digest.
[MinIO](https://images.chainguard.dev/directory/image/minio/specifications)
chạy `/usr/bin/minio server /data`. Giữ PVC local-path 10 Gi, đặt UID, GID
và fsGroup 65532. Job PostSync dùng
[MinIO Client](https://images.chainguard.dev/directory/image/minio-client/specifications)
với cùng UID. Init container chạy `/usr/bin/mc mb --ignore-existing`, sau đó
container chính chạy `/usr/bin/mc anonymous set-json`. Downward API đưa
[covers-policy.json](../../deploy/charts/ticketbox-deps/covers-policy.json)
từ annotation vào volume chỉ đọc. Credential chỉ lấy từ Secret. Không phụ
thuộc shell hoặc công cụ bổ sung trong image.

D5 dự kiến chuyển staging sang bucket S3 riêng, giữ key `event-covers/*`.
Sao chép, đối chiếu số object và checksum, thử đọc ảnh cũ và ghi ảnh mới
trước khi đổi traffic. Giữ PVC để quay lui tới khi xác nhận hoàn tất.

### 3.8 Hybrid
- **Site-to-Site VPN:** Virtual Private Gateway, 2 tunnel, định tuyến tĩnh.
- **DMS:** full load + CDC từ Postgres VPS lên RDS (bài migration).
- **DR theo 3 mức:** backup & restore → pilot light → warm standby, kết hợp Route 53 failover; ghi RPO/RTO đo được.

## 4. Khác biệt giữa môi trường

| | dev (máy cá nhân) | stg (VPS, luôn bật) | prod (AWS, bật theo buổi, ngân sách 15 USD/tháng) |
|---|---|---|---|
| Chạy app | `task dev` | k3s + Argo CD | EKS + Argo CD |
| URL web | `localhost:3000` | `vehub-stg.lab.lukeiscoder.com` | `vehub.lab.lukeiscoder.com` |
| Postgres / Redis | Docker Compose | Pod trong k3s | RDS / ElastiCache |
| Ảnh | MinIO | MinIO nội bộ, Traefik GET/HEAD | Bucket S3 prod + CloudFront |
| Email | Mailpit | Mailpit qua tunnel | SES production |
| Turnstile | fake | cloudflare (khoá test) | cloudflare (khoá thật) |
| Secret | `.env` | SOPS + age | Secrets Manager + External Secrets |
| Observability | compose observability | Grafana stack trên VPS | CloudWatch + Grafana VPS |

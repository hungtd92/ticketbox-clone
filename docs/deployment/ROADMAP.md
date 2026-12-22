# Lộ trình triển khai (D1–D9)

> Mỗi milestone là một PR nhỏ, cùng quy trình như các phase trước (AGENTS.md). Khi bắt đầu, thêm các milestone này vào `IMPLEMENTATION_PLAN.md` (Phase D).

| Milestone | Nội dung | Ghi chú |
|---|---|---|
| D1 | Tài khoản AWS an toàn: MFA root, IAM Identity Center, Budgets + cảnh báo, CloudTrail, rà chi phí cũ; Terraform `bootstrap/` (state S3, OIDC provider, 3 role GitHub, **import hosted zone `lab.lukeiscoder.com`**) | Làm trước mọi thứ |
| D2 | Dockerfile cho backend, web, checkin, mock-payment; `images.yml` push ECR qua OIDC (multi-arch, Trivy) | CI/CD phần 1 |
| D3a | VPS, DNS, OIDC, cert-manager, Argo CD, ECR. Không thêm tài nguyên AWS tính giờ, S3 và DNS tính theo sử dụng | [Runbook](D3-RUNBOOK.md) |
| D3b | Helm chart ứng dụng, SOPS, ingress, proxy và Argo Application | GitOps |
| D3c | CI cập nhật tag staging, smoke.yml, xác minh F1 | CI/CD phần 2 |
| D4 | Terraform `network/`: VPC 2 AZ, subnet, NAT instance (NAT Gateway chỉ khi demo), endpoint S3 gateway, Flow Logs. TODO thêm `iam:PassedToService` cho `iam:PassRole` của gha-tf-apply | Networking |
| D5 | Terraform `data/`: RDS (Single-AZ mặc định, Multi-AZ khi demo), ElastiCache (khi demo), S3 + CloudFront OAC, SES, SSM Parameter Store | Thay MinIO, Mailpit |
| D6 | Terraform `ecs/` (đường chính, rẻ) và `eks/` (bật theo buổi) + `edge/`: ALB, ACM, Route 53, WAF; Argo CD prod trên EKS, `promote.yml` | Kubernetes trên AWS theo buổi |
| D7 | Hybrid: Site-to-Site VPN, DMS VPS → RDS, Route 53 failover, bài DR | Hybrid, DR, migration |
| D8 | Event-driven: SNS/SQS cho phát vé/email (M5.6), Lambda thumbnail | Decoupling, serverless |
| D9 | Vận hành: Container Insights, GuardDuty, Config; chạy M4.5 trên AWS với k6 trên EC2 riêng | Khép lại với load test |

`lab-destroy.yml` có từ D4 (khi bắt đầu có tài nguyên tính tiền theo giờ).

## Quyết định đã chốt (2026-12-15)

| Câu hỏi | Quyết định |
|---|---|
| Tài khoản AWS và ngân sách | Tài khoản **đã dùng lâu** (không còn Free Tier). Ngân sách **15 USD/tháng** (cập nhật 2026-12-15, trước đó 50 USD). Region `ap-southeast-1`; `us-east-1` chỉ cho ACM của CloudFront và dịch vụ toàn cục. Email cảnh báo do người dùng tự điền khi chạy Terraform (không commit) |
| VPS | **OVHcloud VPS-3**, 6 vCPU / 12 GB / 100 GB, Singapore, Ubuntu 24.04 LTS. IP công khai nằm trong `terraform.tfvars`/biến CI, không ghi vào tài liệu |
| Môi trường | **dev** = máy cá nhân; **stg** = VPS (luôn bật); **prod** = AWS, ECS Fargate mặc định, EKS theo buổi (chỉ bật khi học, huỷ sau buổi lab). Không có prod-demo trên VPS |
| Domain và DNS | `lukeiscoder.com` đăng ký ở Mắt Bão, DNS giữ ở Mắt Bão (`ns1/ns2.matbao.com`), blog WordPress ở domain gốc giữ nguyên. Nhánh **`lab.lukeiscoder.com` giao cho Route 53** (4 bản ghi NS ở Mắt Bão). Hosted zone đã tạo tay trên AWS → D1 phải `terraform import`, không tạo zone mới |

## Tên host

| Host | Môi trường | Trỏ tới |
|---|---|---|
| `lukeiscoder.com`, `www` | Blog | Hosting Mắt Bão (không đụng tới) |
| `vehub-stg.lab.lukeiscoder.com` | stg | VPS: web + `/api` cùng host |
| `vehub-checkin-stg.lab.lukeiscoder.com` | stg | VPS: PWA check-in |
| `vehub-pay-stg.lab.lukeiscoder.com` | stg | VPS: mock payment |
| `vehub.lab.lukeiscoder.com` | prod | AWS: alias → CloudFront → ALB (ECS hoặc EKS) |
| `vehub-checkin.lab.lukeiscoder.com` | prod | AWS |
| `vehub-pay.lab.lukeiscoder.com` | prod | AWS |

Backend không có host riêng (cookie refresh cùng origin, ADR-002). Grafana không có tên công khai: truy cập qua SSH tunnel hoặc VPN. Subdomain `aws` dự kiến trước đây không cần nữa vì cả nhánh `lab` đã ở Route 53.

## Ngân sách 15 USD/tháng

Ngân sách thấp nên mặc định dùng **cấu hình lab tiết kiệm**; bản HA đầy đủ chỉ dựng trong vài buổi ngắn để thực hành failover, Multi-AZ và các thành phần đắt tiền. Giá dưới đây là ước tính, kiểm tra lại bằng AWS Pricing Calculator trước D4.

| Cấu hình | Gồm | Ước tính khi bật |
|---|---|---|
| **Lab nhẹ** (mặc định) | VPC không NAT Gateway, ALB, ECS Fargate nhỏ hoặc 1 node EC2 Spot, RDS Single-AZ `db.t4g.micro`, Redis chạy trong pod | ~0,05–0,1 USD/giờ |
| **Lab EKS** | Lab nhẹ + EKS control plane + node Spot Graviton + NAT instance (`t4g.nano`) | ~0,15–0,2 USD/giờ |
| **Demo HA** (chỉ vài giờ mỗi buổi) | NAT Gateway, RDS Multi-AZ, ElastiCache, VPC endpoint interface | ~0,35–0,45 USD/giờ |

Phân bổ gợi ý mỗi tháng: khoảng 3 USD cố định (hosted zone, ECR, S3, log) + 40–60 giờ lab nhẹ + 15–20 giờ lab EKS + 3–5 giờ demo HA.

**Quy tắc tiết kiệm (áp dụng từ D1):**
- Budgets: cảnh báo thực tế ở **5 / 10 / 15 USD** và cảnh báo dự báo vượt **15 USD**. Có thêm action dừng lab khi chạm 15 USD là tuỳ chọn ở D4.
- `lab-destroy.yml` chạy **mỗi đêm** từ D4; không để tài nguyên tính giờ qua đêm.
- **Không dùng NAT Gateway mặc định:** node đặt subnet private dùng **NAT instance** `t4g.nano` (ghi lại so sánh với NAT Gateway: chi phí, HA, băng thông), hoặc chỉ dùng VPC endpoint **gateway** cho S3 (miễn phí). VPC endpoint **interface** (tính giờ) chỉ bật trong buổi demo.
- **Secret:** mặc định **SSM Parameter Store SecureString** (gói Standard miễn phí) thay Secrets Manager; Secrets Manager chỉ dùng trong buổi học rotation.
- **KMS:** dùng khoá do AWS quản lý (miễn phí); khoá tự quản (CMK, tính phí theo tháng) chỉ tạo khi học key policy rồi lên lịch xoá.
- **RDS** Single-AZ mặc định, Multi-AZ chỉ trong buổi demo failover; **ElastiCache** chỉ dựng trong buổi demo, còn lại Redis chạy trong pod.
- **EKS** chỉ bật theo buổi (D6, D7, D9); phần Kubernetes hằng ngày học trên k3s của VPS. Học **ECS Fargate** như đường triển khai chính ở prod-lab nhẹ.
- **GuardDuty, AWS Config, Container Insights** bật trong buổi D9 rồi tắt (có phí theo lượng dữ liệu hoặc số tài nguyên).
- CloudTrail chỉ dùng trail quản lý mặc định (miễn phí), log lên S3 có lifecycle.
- Tài khoản đã dùng lâu: ở D1 rà Cost Explorer và Billing để tắt tài nguyên cũ; gắn tag `project=vehub`, bật cost allocation tag.
- Một member account riêng qua Organizations là tuỳ chọn; mặc định **dùng chung tài khoản hiện tại** (hosted zone `lab` đã ở đây).

## Lịch dự kiến

| Thời gian | Milestone | Chủ đề AWS |
|---|---|---|
| 15/12 – 31/12/2026 | D1, D2, D3 | IAM, Identity Center, S3, ECR, OIDC, CI/CD |
| 01/01 – 25/01/2027 | D4, D5, D6 | VPC, NAT, endpoint, RDS, ElastiCache, ELB, Route 53, CloudFront, ECS/EKS |
| 26/01 – 15/02/2027 | D7, D8 | VPN, DR, DMS, SQS/SNS/EventBridge, Lambda |
| 16/02 – 28/02/2027 | D9, M4.5 trên AWS | CloudWatch, GuardDuty, Config, tối ưu chi phí |

Lịch chỉ để tham khảo. Nếu chậm, ưu tiên giữ D4–D6 (mạng, dữ liệu, tính toán là nền cho các milestone sau) và rút gọn D8–D9.

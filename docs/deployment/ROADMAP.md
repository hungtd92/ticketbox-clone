# Lộ trình triển khai (D1–D9)

> Mỗi milestone là một PR nhỏ, cùng quy trình như các phase trước (AGENTS.md). Khi bắt đầu, thêm các milestone này vào `IMPLEMENTATION_PLAN.md` (Phase D).

| Milestone | Nội dung | Ghi chú |
|---|---|---|
| D1 | Tài khoản AWS an toàn: MFA root, IAM Identity Center, Budgets + cảnh báo, CloudTrail; Terraform `bootstrap/` (state S3, OIDC provider, 3 role GitHub) | Làm trước mọi thứ |
| D2 | Dockerfile cho backend, web, checkin, mock-payment; `images.yml` push ECR qua OIDC (multi-arch, Trivy) | CI/CD phần 1 |
| D3 | VPS: k3s, Argo CD, Helm chart `deploy/charts/ticketbox`, `envs/staging`, SOPS; `smoke.yml` | CI/CD phần 2 |
| D4 | Terraform `network/`: VPC 2 AZ, subnet, NAT, VPC endpoint, Flow Logs | Networking |
| D5 | Terraform `data/`: RDS Multi-AZ, ElastiCache, S3 + CloudFront OAC, SES, Secrets Manager, KMS | Thay MinIO, Mailpit |
| D6 | Terraform `eks/` + `edge/`: EKS, add-on, IRSA/Pod Identity, ALB, ACM, Route 53, WAF; Argo CD prod, `promote.yml` | Kubernetes chính |
| D7 | Hybrid: Site-to-Site VPN, DMS VPS → RDS, Route 53 failover, bài DR | Hybrid, DR, migration |
| D8 | Event-driven: SNS/SQS cho phát vé/email (M5.6), Lambda thumbnail | Decoupling, serverless |
| D9 | Vận hành: Container Insights, GuardDuty, Config; chạy M4.5 trên AWS với k6 trên EC2 riêng | Khép lại với load test |

`lab-destroy.yml` có từ D4 (khi bắt đầu có tài nguyên tính tiền theo giờ).

## Đối chiếu miền thi SAA-C03

| Miền | Trọng số | Thực hành trong dự án |
|---|---|---|
| Design Secure Architectures | 30% | IRSA/Pod Identity, OIDC cho CI, Secrets Manager + KMS, WAF, SG theo tầng, S3 OAC, CloudTrail, GuardDuty |
| Design Resilient Architectures | 26% | VPC 2 AZ, RDS Multi-AZ, node 2 AZ, SQS decoupling, Route 53 failover, 3 mức DR |
| Design High-Performing Architectures | 24% | ElastiCache, CloudFront, ALB, HPA + Karpenter, read replica, load test trên AWS |
| Design Cost-Optimized Architectures | 20% | Spot + Graviton, VPC endpoint giảm phí NAT, S3 lifecycle, Budgets, huỷ lab |

Đề thi dựa trên AWS Well-Architected Framework; kiểm tra lại exam guide chính thức trước khi thi.

## Kiểm soát chi phí

- Mọi tài nguyên AWS tạo bằng Terraform; xong buổi học chạy `lab-destroy.yml` hoặc `terraform destroy`.
- Tài nguyên tính tiền theo giờ dù không dùng: control plane EKS, NAT Gateway, ALB, RDS Multi-AZ, ElastiCache, VPC endpoint interface.
- Budgets cảnh báo ở hai mức (ví dụ 10 và 25 USD) từ D1.
- VPS gánh phần luôn bật; AWS chỉ bật khi học.
- Kiểm tra chương trình Free Tier/credit hiện hành trước khi tạo tài khoản.

## Câu hỏi cần chốt trước D1

- Tài khoản AWS và ngân sách tháng.
- Nhà cung cấp và cấu hình VPS.
- Domain và nơi quản lý DNS (Cloudflare hay Route 53).
- Thời điểm dự định thi (ưu tiên milestone theo trọng số đề).

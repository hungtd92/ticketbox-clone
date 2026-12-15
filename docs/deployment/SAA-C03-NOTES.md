# Ghi chú: đối chiếu lab với AWS Certified Solutions Architect – Associate (SAA-C03)

> Ghi chú phụ, không phải yêu cầu của dự án. Lộ trình chính nằm ở [ROADMAP.md](ROADMAP.md).
> Đề thi dựa trên AWS Well-Architected Framework; kiểm tra lại exam guide chính thức (trọng số, phạm vi) trước khi ôn.

## Đối chiếu miền thi với phần thực hành

| Miền | Trọng số | Thực hành trong dự án | Milestone |
|---|---|---|---|
| Design Secure Architectures | 30% | IRSA/Pod Identity, OIDC cho CI, SSM Parameter Store / Secrets Manager + KMS, WAF, security group theo tầng, S3 OAC, CloudTrail, GuardDuty | D1, D5, D6, D9 |
| Design Resilient Architectures | 26% | VPC 2 AZ, RDS Multi-AZ, node 2 AZ, SQS decoupling + DLQ, Route 53 failover, 3 mức DR | D4, D5, D7, D8 |
| Design High-Performing Architectures | 24% | ElastiCache, CloudFront, ALB, HPA + Karpenter, read replica, load test trên AWS | D5, D6, D9 |
| Design Cost-Optimized Architectures | 20% | Spot + Graviton, VPC endpoint giảm phí NAT, NAT instance, S3 lifecycle, Budgets, huỷ lab | D4, D6, mọi buổi lab |

## Các cặp so sánh hay gặp, gắn với quyết định trong lab

| So sánh | Lab chọn | Ghi lại khi làm |
|---|---|---|
| NAT instance vs NAT Gateway | NAT instance mặc định, NAT Gateway khi demo | Chi phí, HA theo AZ, băng thông, quản trị |
| SSM Parameter Store vs Secrets Manager | Parameter Store mặc định | Rotation tự động, chi phí, giới hạn kích thước |
| Khoá KMS do AWS quản lý vs CMK | AWS managed mặc định | Key policy, xoay khoá, chia sẻ chéo tài khoản |
| RDS Single-AZ vs Multi-AZ vs read replica | Single-AZ mặc định, Multi-AZ khi demo | Failover tự động vs mở rộng đọc, RPO/RTO |
| ECS Fargate vs EKS | ECS là đường chính, EKS theo buổi | Chi phí control plane, mức kiểm soát, vận hành |
| VPC endpoint gateway vs interface | Gateway (S3) luôn bật, interface khi demo | Dịch vụ hỗ trợ, chi phí theo giờ |
| CloudFront + S3 OAC vs bucket public | OAC | Chặn truy cập thẳng bucket |
| Route 53 routing policy | Failover (D7), thử weighted/latency | Health check, alias vs CNAME |
| 4 chiến lược DR | Backup & restore → pilot light → warm standby (D7) | RPO/RTO đo được, chi phí từng mức |
| Site-to-Site VPN vs Direct Connect | VPN (D7) | Băng thông, độ trễ, thời gian triển khai |

## Lịch ôn song song (nếu thi khoảng tháng 3/2027)

| Thời gian | Milestone | Ôn song song |
|---|---|---|
| 15/12 – 31/12/2026 | D1, D2, D3 | IAM, Organizations, S3, ECR, CI/CD |
| 01/01 – 25/01/2027 | D4, D5, D6 | VPC, NAT, endpoint, RDS, ElastiCache, ELB, Route 53, CloudFront, EKS/ECS |
| 26/01 – 15/02/2027 | D7, D8 | VPN, DR, DMS, SQS/SNS/EventBridge, Lambda |
| 16/02 – 28/02/2027 | D9, M4.5 trên AWS | CloudWatch, GuardDuty, Config, tối ưu chi phí |
| 01/03/2027 – ngày thi | Không thêm milestone | Đề luyện, ôn theo miền điểm yếu |

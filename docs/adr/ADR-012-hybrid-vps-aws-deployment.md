# ADR-012 · Triển khai kết hợp VPS (on-prem giả lập) và AWS, CI/CD theo GitOps

- **Ngày:** 2026-12-12 (cập nhật 2026-12-15) · **Trạng thái:** Chấp nhận
- **Liên quan:** ADR-001 (modular monolith), ADR-003 (S3 API), ADR-008, ADR-009, ADR-011, `docs/deployment/`

## Bối cảnh
MVP (Phase 0–4) chạy local. Mục tiêu tiếp theo: học AWS thực hành (Kubernetes, CI/CD, chủ đề SAA-C03) và có môi trường demo, với chi phí thấp.

## Quyết định
1. **VPS đóng vai on-premises** (k3s staging luôn bật, Grafana, Postgres nguồn cho DR/DMS, đầu VPN). **AWS là môi trường học chính** (VPC 2 AZ, EKS, RDS, ElastiCache, S3, SES, SQS/SNS, edge), dựng bằng Terraform và huỷ sau mỗi buổi lab.
2. **Postgres và Redis luôn nằm cùng nơi với ứng dụng** của môi trường đó; không gọi DB/cache vắt qua VPS ↔ AWS.
3. **CI/CD theo GitOps:** GitHub Actions build image một lần, push ECR, ghi tag vào `deploy/`; Argo CD trong mỗi cluster kéo về. Promote staging → prod bằng tag cùng digest, qua GitHub Environment có người duyệt.
4. **CI không dùng access key AWS tĩnh:** assume IAM role qua OIDC, trust giới hạn repo/nhánh/environment.
5. **DNS:** domain `lukeiscoder.com` và DNS giữ ở Mắt Bão (blog ở domain gốc không đổi). Nhánh `lab.lukeiscoder.com` giao cho Route 53 bằng bản ghi NS; mọi host của dự án nằm dưới `lab.` (stg: `vehub-stg.lab…`, prod: `vehub.lab…`). Hosted zone nằm trong stack `bootstrap/`, không bị huỷ theo lab.
6. **Môi trường:** dev trên máy cá nhân, stg trên VPS (OVHcloud VPS-3, luôn bật), prod trên AWS (chỉ bật khi học). Ngân sách AWS **15 USD/tháng**: mặc định cấu hình lab tiết kiệm (NAT instance, RDS Single-AZ, Redis trong pod, SSM Parameter Store, ECS Fargate là đường chính), EKS và các thành phần HA chỉ dựng theo buổi.
7. **Hạ tầng AWS chỉ tạo qua Terraform** trong `infra/terraform/`; Helm chart và giá trị môi trường trong `deploy/`. Vẫn một monorepo.

## Hệ quả
- Học được hybrid networking, DR, migration ngoài phần cloud-native.
- Chi phí AWS phụ thuộc kỷ luật huỷ tài nguyên → `lab-destroy.yml` và Budgets là bắt buộc.
- Thêm thư mục cấp cao `deploy/` và `infra/terraform/` (đã ghi trong CODEBASE.md).
- ElastiCache không dùng AOF như Redis dev: chấp nhận vì cấu hình bền đã ở DB (PM-008); trạng thái tạm (vị trí chờ) có thể mất.

## Phương án đã cân nhắc
- **Chỉ VPS:** rẻ nhất nhưng không học được dịch vụ AWS.
- **Chỉ AWS:** tốn chi phí cho môi trường luôn bật; không có bài hybrid.
- **Chuyển toàn bộ DNS sang Cloudflare:** có API và Cloudflare Access, nhưng phải di chuyển bản ghi của blog và email; người dùng chọn giữ nguyên Mắt Bão. Giao riêng nhánh `lab` cho Route 53 vẫn tự động hoá được và học đúng Route 53.
- **CI đẩy thẳng `kubectl apply`:** đơn giản hơn nhưng phải cấp kubeconfig cho CI; chọn GitOps để an toàn hơn và rollback bằng git.

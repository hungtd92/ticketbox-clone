# Deployment — VéHub (Ticketbox Clone)

> Thiết kế triển khai kết hợp **VPS + AWS**, phục vụ hai mục tiêu: học AWS thực hành (Kubernetes, CI/CD, networking, dữ liệu, bảo mật) và có môi trường demo luôn bật với chi phí thấp.
> Quyết định kiến trúc: `docs/adr/ADR-012-hybrid-vps-aws-deployment.md`. Vị trí file: `CODEBASE.md`.

## Thiết kế

| File | Nội dung |
|---|---|
| [D3-RUNBOOK.md](D3-RUNBOOK.md) | D3a · VPS và platform. [D3b](D3-RUNBOOK.md#7-d3b) · GitOps, SOPS, Helm và kiểm tra F1. D3c · tự đồng bộ và smoke |
| [D3-REPORT.md](D3-REPORT.md) | Hoàn tất 23/12/2026 · Bằng chứng GitOps staging, smoke và việc chuyển tiếp |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Sơ đồ kiến trúc, vai trò VPS/AWS, chi tiết từng thành phần |
| [CICD.md](CICD.md) | Luồng GitOps, workflow GitHub Actions, IAM qua OIDC, secret, migration, rollback |
| [ROADMAP.md](ROADMAP.md) | Lộ trình D1–D9, quyết định đã chốt, tên host, ngân sách và lịch dự kiến |
| [SAA-C03-NOTES.md](SAA-C03-NOTES.md) | Ghi chú phụ: đối chiếu lab với miền thi SAA-C03, các cặp so sánh, lịch ôn song song |

## Runbook và báo cáo theo milestone

| Milestone | Runbook (cách làm, xử lý sự cố) | Báo cáo hoàn thành |
|---|---|---|
| D1 · AWS bootstrap | [D1-RUNBOOK.md](D1-RUNBOOK.md) | [D1-REPORT.md](D1-REPORT.md) |
| D2 · Container và pipeline image | [D2-RUNBOOK.md](D2-RUNBOOK.md) | [D2-REPORT.md](D2-REPORT.md) |

Mỗi milestone D có một runbook (người dùng làm theo) và một báo cáo (đã làm gì, sự cố, bằng chứng hoàn thành, việc còn lại). Sự cố chi tiết nằm ở `docs/postmortems/`.

D3b dùng [nhánh môi trường](../adr/ADR-014-staging-branch.md). Sau khi chuẩn bị
Secret mã hoá và image, chủ dự án chạy `task gitops:sync-staging TAG=sha-<7>`
trên main rồi review và push riêng. Đây là bước bootstrap. Từ D3c, Images gọi GitOps staging sau khi push đủ bốn image. Push main chỉ đổi deploy tự đồng bộ và giữ tag. Staging smoke kiểm tra chỉ đọc.

## Nguyên tắc chính

1. **VPS đóng vai on-premises**, AWS là môi trường học chính. Có cả hai để thực hành hybrid (Site-to-Site VPN), DR và migration.
2. **Thứ bị gọi nhiều lần trong một request (Postgres, Redis) đặt cạnh ứng dụng**, không vắt qua VPS ↔ AWS (vài chục ms mỗi lượt).
3. **GitOps:** GitHub Actions chỉ build image và ghi tag vào `deploy/`; Argo CD trong từng cluster kéo về. Actions không giữ kubeconfig.
4. **Build một lần, promote bằng tag:** staging và prod chạy cùng digest image; image không nhúng cấu hình theo môi trường lúc build.
5. **Không có access key AWS tĩnh trong CI:** GitHub Actions assume IAM role qua OIDC.
6. **Mọi thứ trên AWS bằng Terraform**, huỷ được bằng một lệnh; các tài nguyên tính tiền theo giờ huỷ sau mỗi buổi lab.

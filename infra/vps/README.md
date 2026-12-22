# Bootstrap Ubuntu 24.04

Chủ VPS kiểm tra snapshot, console OVH và làm theo [D3 runbook](../../docs/deployment/D3-RUNBOOK.md).
Chạy bằng sudo từ bản đã kiểm tra, chỉ root được sửa. Không nạp env từ repo.

1. `10-harden.sh` nhận DEPLOY_PUBLIC_KEY (đường dẫn public key), quản lý toàn bộ authorized_keys của deploy. Giữ phiên hiện tại để thử phiên thứ hai.
2. `20-k3s.sh` nhận ISSUER_URL, quản lý config.yaml và restart k3s. Xuất hai JSON công khai, bật provider trước bước tiếp.
3. `30-platform.sh` nhận CERT_ROLE_ARN, ECR_ROLE_ARN, ACME_EMAIL và ACME_ENV (mặc định staging). Chạy lại sẽ reconcile Helm, giữ Secret hiện có và chạy một Job mới.

Nếu SSH lỗi dùng console khôi phục drop-in hoặc snapshot. Sau khi sửa lỗi cấu hình chạy lại đúng bước, kiểm tra issuer/JWKS trước khi tiếp tục. Khi phục hồi snapshot khác khoá phải xuất bản lại JWKS.

# PM-011 · GitHub OIDC bị từ chối khi subject chứa ID

- **Ngày phát hiện:** 2026-12-16 · **Milestone:** D1 · **Mức độ:** Thấp · **Trạng thái:** Đang sửa
- **Phát hiện bằng:** GitHub Actions báo `Not authorized to perform sts:AssumeRoleWithWebIdentity`.

## Tóm tắt
STS từ chối cấp thông tin xác thực tạm thời cho workflow dù tên repo đúng.

## Ảnh hưởng
Cả ba role CI dùng chung cách tạo subject. Các bước push ECR, plan và apply đều có thể bị chặn trước khi gọi dịch vụ đích.

## Nguyên nhân gốc
Bootstrap tự ghép `repo:<owner>/<repo>` từ tên repo. GitHub phát hành immutable subject có thêm ID sau cả owner và repo. Điều kiện `StringEquals` thất bại ngay ở tiền tố.

## Cách sửa
Thay `github_repo` bằng `github_sub_prefix` trong bootstrap. Giữ nguyên audience và các hậu tố giới hạn nhánh, PR và environment. Không thêm phương án khớp tên cũ.

## Phòng ngừa
Terraform kiểm tra cả hai ID dạng số và từ chối tiền tố chứa hậu tố. Rà soát plan chỉ sửa trust của ba role rồi kiểm tra OIDC trên main sau khi áp dụng.

## Bài học
Luôn lấy tiền tố từ API GitHub và đối chiếu subject thực tế trong CloudTrail khi có dữ liệu. Tên hiển thị của repo không đủ để suy ra claim.

## Liên kết
[Runbook D1](../deployment/D1-RUNBOOK.md) · [Trust policy](../../infra/terraform/bootstrap/iam.tf)

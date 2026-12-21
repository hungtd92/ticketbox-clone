# ADR-013 · VPS dùng k3s làm OIDC provider cho IAM

Chấp nhận · D3a · 2026-12-21

k3s ký token ServiceAccount và dùng URL HTTPS của bucket S3 regional làm issuer.
Chỉ discovery và JWKS được đọc công khai. Sau khi chủ hạ tầng xuất bản hai
object, Terraform tạo IAM OIDC provider và hai role có boundary. Mỗi trust
policy khớp chính xác sub và aud. Pod nhận projected token cho sts.amazonaws.com
và AWS_ROLE_ARN, AWS_WEB_IDENTITY_TOKEN_FILE. STS cấp phiên ngắn hạn.

vehub-boundary chặn IAM user. IAM Roles Anywhere cần signing helper trên host.
Cả hai phương án đã loại. Người có quyền thay JWKS, ký token hoặc tạo pod dùng
hai SA có thể dùng các role tương ứng. Giới hạn quyền ghi bucket và quản trị
namespace, cập nhật JWKS khi xoay khoá. Token STS cũng thuộc api-audiences
theo yêu cầu lab, nên phải bảo vệ như token Kubernetes.

## Ngoại lệ AGENTS.md §2.1.7 cho image nền tảng

D3a ghim Traefik theo phiên bản k3s, cert-manager và Argo CD theo phiên bản
Helm chart, kể cả container phụ do chart cung cấp. Khi chart chậm hơn bản vá
Argo CD, ghim thêm global.image.tag trong values. Không ghim digest riêng
cho nhóm này. Tag có thể bị thay đổi ở registry, nên khi nâng phiên bản
phải kiểm tra nguồn phát hành, checksum gói cài, render và rà lại image.
Ngoại lệ chỉ áp dụng cho cách tham chiếu image của ba thành phần trên.
Hai image của Job ECR vẫn dùng digest. Quy tắc cho image ứng dụng giữ nguyên.

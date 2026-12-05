# ADR-003 — Image MinIO từ Chainguard

**Trạng thái** Đã chấp nhận trong M1.4.

Từ tháng 10/2025, MinIO ngừng phát hành container image Community Edition và chuyển sang phân phối mã nguồn. Hạ tầng dev và integration test dùng image server và client do Chainguard duy trì, dựng lại từ mã nguồn và cập nhật để vá CVE. [Thông báo về image MinIO của Chainguard](https://www.chainguard.dev/unchained/secure-and-free-minio-chainguard-containers)

Hai image được ghim bằng SHA-256 digest trong `infra/docker-compose.yml`, kèm tag và ngày lấy digest. Testcontainers đọc chung các giá trị này. Khi cập nhật digest, kiểm tra lại khởi động, tạo bucket và upload ảnh.

RustFS là phương án dự phòng. RustFS tương thích S3, nên luồng ảnh hiện tại có thể tiếp tục dùng AWS SDK v2 với endpoint và thông tin kết nối tương ứng. [Thông tin tương thích S3 của RustFS](https://images.chainguard.dev/directory/image/rustfs/overview)

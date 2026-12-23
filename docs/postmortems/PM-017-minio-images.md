# PM-017 · MinIO ngừng phát hành image cộng đồng

- **Ngày phát hiện:** 2026-12-22 · **Milestone:** D3b · **Mức độ:** Trung bình · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Chủ VPS báo pod `minio-0` bị `ImagePullBackOff` khi bootstrap staging.

## Tóm tắt

Theo báo cáo từ staging, truy cập công khai hai repo `quay.io/minio/minio` và
`quay.io/minio/mc` trả 401. StatefulSet không khởi động được nên Job PostSync
tạo bucket chưa chạy. Cả hai tham chiếu image đều cần thay.

## Ảnh hưởng

Staging không thể lưu và phục vụ ảnh bìa. Quy trình bootstrap chờ
`ticketbox-deps` Healthy trước khi tạo Application cho bốn app. Compose dev và
OrganizerIT đã dùng Chainguard nên không phát hiện lỗi truy cập Quay.

## Nguyên nhân gốc

[MinIO Community](https://github.com/minio/minio#readme) chuyển sang phân phối
mã nguồn. Trạng thái 401 là quan sát của chủ VPS, không đủ để kết luận mọi
manifest lịch sử đã bị xoá. Ghim digest cố định nội dung nhưng không đảm bảo
registry tiếp tục cho pull. Kiểm tra schema Helm không tải các image.

## Cách sửa

Đã cân nhắc tự build từ source, dùng image Chainguard đã có ở dev hoặc chuyển
ngay sang S3. Chọn Chainguard để dùng cùng artifact giữa staging và Testcontainers,
không thêm pipeline build hay thay đổi hạ tầng AWS trong D3b.

Ngày 2026-12-22, tra `docker buildx imagetools inspect` trên hai tag công khai
`latest` và đọc cấu hình theo digest. Cả hai OCI index có linux/amd64 và
linux/arm64, UID mặc định 65532. Chỉ ghim digest index trong cấu hình chạy.

| Nguồn | Digest |
|---|---|
| [cgr.dev/chainguard/minio](https://images.chainguard.dev/directory/image/minio/specifications) | `sha256:bfa661bc333439608b9b8c84e97db9c9129345c03f200de971f75ab80f97f01b` |
| [cgr.dev/chainguard/minio-client](https://images.chainguard.dev/directory/image/minio-client/specifications) | `sha256:8e650b42b87a4a9e36bb20df23773d800380a9e71ae5e093d2c0fc351b55083b` |

Chạy `/usr/bin/minio server /data`, giữ PVC, đặt UID/GID và fsGroup 65532.
Job dùng `/usr/bin/mc` trực tiếp để tạo bucket và đặt policy. Chỉ cho phép đọc
ẩn danh object thuộc `covers/event-covers/*`. Chủ VPS đã xác nhận ảnh hoạt động trên staging trong D3b.

## Phòng ngừa

`task deploy:lint` so sánh digest Compose và manifest staging. OrganizerIT dùng
image từ Compose và policy của chart để thử tạo bucket hai lần, GET/HEAD và các
trường hợp bị từ chối. Kết quả local đạt 10/10 OrganizerIT và 144/144
tài nguyên qua kubeconform. D5 chuyển staging sang S3 riêng, đối chiếu dữ liệu và thử
đường đọc/ghi trước khi ngừng MinIO.

## Bài học

Kiểm tra cùng image và policy giúp phát hiện lỗi tích hợp trước khi triển khai.
Vẫn cần kiểm tra pull từ node đích và quyền ghi trên PVC thật.

## Liên kết

[Commit 227e298](https://github.com/hungtd92/ticketbox-clone/commit/227e298) sửa MinIO ghi nhầm `(PM-016)` trong tiêu đề. Mã đúng là **PM-017**. [PM-016](PM-016-images-required-checks.md) ghi nhận sự cố bốn check inspect.

[Kiến trúc §3.7](../deployment/ARCHITECTURE.md#37-phía-vps) ·
[Runbook D3b](../deployment/D3-RUNBOOK.md#76-xác-minh-gỡ-lỗi-và-rollback) ·
[Nhật ký](../../IMPLEMENTATION_PLAN.md#nhật-ký)

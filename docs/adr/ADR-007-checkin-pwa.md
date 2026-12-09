# ADR-007 PWA check-in ngoại tuyến

## Quyết định

Service worker tự viết, chỉ đăng ký ở bản production. Cache vỏ ứng dụng và
tài nguyên Next.js để mở lại màn quét ngoại tuyến. Manifest vé và nhật ký
quét lưu trong IndexedDB qua `idb`. Các yêu cầu API đi thẳng qua mạng.

Xác thực QR Ed25519 bằng `@noble/ed25519` và public key trong manifest.
Ưu tiên `BarcodeDetector` trên thiết bị hỗ trợ, dùng `jsqr` trên canvas
khi thiếu API và có ô nhập thủ công khi thiếu quyền camera.

## Hệ quả

Thiết bị cần tải manifest và mở màn quét khi có mạng trước khi ra cổng.
Server đối soát lượt quét khi thiết bị kết nối lại.

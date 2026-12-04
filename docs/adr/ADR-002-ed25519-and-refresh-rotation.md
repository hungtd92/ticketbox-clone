# ADR-002 — Ed25519 và xoay vòng refresh token

**Trạng thái** Đã chấp nhận trong M1.1.

Access token hết hạn sau 15 phút, ký Ed25519 với `alg=EdDSA` và `kid`. Backend xác minh bằng đúng public key công bố qua JWKS. Các service Go ở Phase 6 dùng cùng JWKS để xác minh token và tiếp tục kiểm tra issuer, audience và thời hạn.

Refresh token ngẫu nhiên 256 bit nằm trong cookie HttpOnly, Secure, SameSite=Lax, có hạn 7 ngày. PostgreSQL giữ SHA-256 của token. Mỗi lượt refresh thu hồi token cũ và cấp token mới trong cùng family. Gặp lại token đã thu hồi sẽ thu hồi cả family. Các giao dịch trong cùng family khoá chung bản ghi gốc để nhất quán khi refresh đồng thời.

Khoá riêng được cấu hình qua đường dẫn từ môi trường. Script dev tạo khoá trong thư mục cache được Git bỏ qua.

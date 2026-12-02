# AGENTS.md — Quy tắc cho AI agent

> File luật của dự án Ticketbox Clone. Áp dụng cho mọi AI coding agent (Codex, Claude Code…).
> `CLAUDE.md` chỉ import file này. **Chỉ sửa quy tắc ở đây.**

## 0. Trước khi làm bất kỳ task nào

1. Đọc `IMPLEMENTATION_PLAN.md`, xác định **milestone đang làm** (`[~]`, hoặc `[ ]` đầu tiên).
2. Đọc phần liên quan trong `SPEC.md` (chức năng, edge case, acceptance criteria) và `ARCHITECTURE.md`. Trước khi tạo file mới, tra vị trí đúng trong `CODEBASE.md`.
3. Chỉ làm đúng phạm vi milestone đó. **Không** làm trước milestone sau, **không** thêm tính năng ngoài `SPEC.md`.
4. Gặp điều không rõ, mâu thuẫn giữa các tài liệu, hoặc cần vượt phạm vi → dừng lại, ghi vào "Câu hỏi mở" trong `IMPLEMENTATION_PLAN.md`, báo cho người dùng.

## 1. Lệnh thường dùng

```bash
task dev        # bật hạ tầng (docker compose) + backend + web
task gen        # sinh code từ api/openapi.yaml và proto/
task test       # gradle test + test FE
task lint       # spotless/checkstyle, buf lint, eslint
task seed       # seed dữ liệu mẫu
task load       # chạy k6 (Phase 4)
```

## 2. Quy tắc kiến trúc

1. **Core nóng** (`backend/modules/queue`, `backend/modules/inventory`, `backend/modules/checkin`) tuân thủ 7 quy tắc ở `ARCHITECTURE.md` mục 4. Module khác chỉ được phụ thuộc vào package `api` của chúng, **không bao giờ** vào `internal`.
2. **Contract trước, code sau:** sửa `api/openapi.yaml` hoặc `proto/` → `task gen` → rồi mới implement. Không sửa tay `backend/contracts` và `packages/api-client`. Không tạo thay đổi phá vỡ proto (`buf breaking` phải pass).
3. Mọi thay đổi số lượng vé phải đi qua `InventoryPort`. **Cấm** truy cập schema `inventory` từ module khác.
4. Core nóng chỉ dùng **jOOQ** và file Lua trong `scripts/redis/`. Không JPA, không viết Lua inline trong Java.
5. Phần CRUD trong `backend/core` dùng JPA được, nhưng mỗi package Spring Modulith chỉ gọi nhau qua service public hoặc domain event. Test `ApplicationModules.of(App.class).verify()` phải pass.
6. Side effect (email, phát hành vé, analytics, đồng bộ search) chỉ đi qua domain event + `@ApplicationModuleListener`; việc hẹn giờ dùng JobRunr. **Không** gọi trực tiếp trong transaction.
7. Không dùng chung transaction giữa các module. Không thêm foreign key giữa các schema.

## 3. Quy tắc code

- Java 21, Spring Boot 3. Dùng `record` cho DTO nội bộ; DTO của port dùng message sinh từ proto.
- Mọi endpoint `POST` ghi dữ liệu nhận header `Idempotency-Key`; mọi thao tác ghi của core nóng idempotent theo `requestId`.
- Lỗi nghiệp vụ là exception riêng của module, map sang RFC 9457 trong `platform` với trường `code` ổn định (`sold_out`, `hold_expired`, `limit_exceeded`, `queue_token_invalid`...).
- Tiền là `long` (VND), thời gian là `Instant` / `timestamptz`, ID là UUIDv7.
- Không log email/số điện thoại đầy đủ, token, OTP, khoá bí mật.
- Secrets chỉ qua biến môi trường; cập nhật `.env.example` khi thêm biến mới.
- FE: TypeScript strict, gọi API **chỉ** qua `packages/api-client`, server state dùng TanStack Query.

## 4. Quy tắc test

- Viết test **trước hoặc cùng lúc** với code.
- Mọi thao tác ghi liên quan tới tồn kho, đơn hàng, thanh toán, check-in phải có **test đồng thời** chạy với Testcontainers (Postgres + Redis thật). Mẫu: N virtual thread tranh K vé → đúng K thành công, không âm kho.
- Mỗi edge case trong `SPEC.md` mục 5 thuộc milestone đang làm phải có test tương ứng, đặt tên test theo mã (ví dụ `E3_duplicateWebhook_issuesTicketsOnce`).
- Không mock Postgres/Redis trong test của core nóng.

## 5. Định nghĩa "xong" cho một milestone

- [ ] Mọi mục trong milestone đã làm, mục "Kiểm tra" đạt.
- [ ] `task lint` và `task test` pass; `task gen` không tạo diff.
- [ ] Không thêm tính năng ngoài phạm vi milestone.
- [ ] Cập nhật `IMPLEMENTATION_PLAN.md`: đánh dấu `[x]`, thêm một dòng vào "Nhật ký".
- [ ] Nếu có quyết định kiến trúc mới: thêm file ADR ngắn trong `docs/adr/` (ADR-001 ghi quyết định dùng Spring modular monolith và kế hoạch tách core nóng sang Go).
- [ ] Commit theo Conventional Commits, ví dụ `feat(inventory): hold with redis lua and db guard`.

## 6. Những điều KHÔNG làm

- Không tự đổi tech stack, không thêm thư viện lớn mà không ghi ADR.
- Không tách microservice trước Phase 6. Không tách repo (codebase là một monorepo, xem `CODEBASE.md`).
- Không tạo thư mục cấp cao mới hoặc đặt file sai vị trí so với `CODEBASE.md`.
- Không sửa file sinh tự động.
- Không xoá hoặc làm yếu test có sẵn để CI xanh.
- Không làm các mục trong "Ngoài phạm vi" của `SPEC.md`.

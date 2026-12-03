# CLAUDE.md

Quy tắc của dự án nằm trong `AGENTS.md` (dùng chung cho Codex và Claude Code). Không chép lại quy tắc vào file này, để hai file không bị lệch nhau.

@AGENTS.md

## Ghi chú riêng cho Claude Code

- Trước mỗi phiên, đọc `IMPLEMENTATION_PLAN.md` để biết milestone đang làm.
- Dùng plan mode cho milestone có từ 3 bước trở lên; trình bày kế hoạch trước khi sửa code.
- Sau khi xong một milestone, chạy `task lint` và `task test:unit`; lệnh cần Docker (`task test:integration`, `task infra:up`…) xin quyền theo mục 1.1 của `AGENTS.md`; rồi cập nhật `IMPLEMENTATION_PLAN.md`.

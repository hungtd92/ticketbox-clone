# CLAUDE.md

Quy tắc của dự án nằm trong `AGENTS.md` (dùng chung cho Codex và Claude Code). Không chép lại quy tắc vào file này, để hai file không bị lệch nhau.

@AGENTS.md

## Ghi chú riêng cho Claude Code

- Trước mỗi phiên, đọc `IMPLEMENTATION_PLAN.md` (hoặc chạy `task progress`) để biết milestone đang làm.
- Dùng plan mode cho milestone có từ 3 bước trở lên; trình bày kế hoạch trước khi sửa code.
- Lệnh chia hai nhóm như `AGENTS.md` mục 1: nhóm A chạy tự do; nhóm B (Gradle, Docker, tải dependency, gọi localhost) chỉ chạy khi người dùng cho phép, mỗi lần một lệnh, kèm lý do.
- Không `git commit` / `git push`. Xong milestone thì in lệnh commit gợi ý (`AGENTS.md` mục 5) và cập nhật `IMPLEMENTATION_PLAN.md`.

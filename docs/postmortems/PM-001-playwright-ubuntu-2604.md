# PM-001 · Playwright 1.58 không chạy trên runner Ubuntu 26.04

- **Ngày phát hiện:** 2026-12-08 · **Milestone:** M2.6 · **Mức độ:** Thấp · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Workflow `e2e` trên `main` báo `Playwright does not support chromium on ubuntu26.04-x64`

## Tóm tắt
Workflow E2E đỏ ở bước cài trình duyệt, dù code M2.6 không đổi gì liên quan.

## Ảnh hưởng
Mất kiểm tra E2E trên CI cho tới khi sửa. Không ảnh hưởng ứng dụng.

## Nguyên nhân gốc
GitHub chuyển nhãn `ubuntu-latest` từ Ubuntu 24.04 sang 26.04 (19/10–19/11/2026). Playwright 1.50–1.60 nhận ra 26.04 nhưng không có bản trình duyệt cho nền tảng này; hỗ trợ có từ 1.61. Workflow dùng `ubuntu-latest` nên đổi image mà không ai chủ động.

## Cách sửa
- Nâng `@playwright/test` lên 1.65.2 (`pnpm -r update "@playwright/test@^1.61.1"`), commit `pnpm-lock.yaml`.
- `e2e.yml`: `runs-on: ubuntu-26.04` thay `ubuntu-latest`; thêm bước in phiên bản Playwright.

## Phòng ngừa
- Ghi rõ phiên bản runner trong workflow, không dùng `-latest`, để tự quyết thời điểm nâng cấp.
- Log CI in phiên bản công cụ quan trọng để chẩn đoán nhanh.

## Bài học
Nhãn `*-latest` là phụ thuộc trôi nổi giống dependency không ghim. CI có thể đỏ dù không ai đổi code.

## Liên kết
Nhánh `ci/playwright-ubuntu-26`, commit `ci: bump Playwright to 1.65 and pin e2e runner to ubuntu-26.04`.

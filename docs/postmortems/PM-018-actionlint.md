# PM-018 · Actionlint từ chối alias YAML trong workflow

- **Ngày phát hiện:** 2026-12-23 · **Milestone:** D3c · **Mức độ:** Thấp · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** Job actionlint của Deploy lint

## Tóm tắt
CI báo lỗi alias trong Deploy lint và Images, label ubuntu-26.04 cùng SC2034 và SC2016.

## Ảnh hưởng
Job kiểm tra workflow đỏ. Bốn check inspect cần giữ nguyên tên để đáp ứng ruleset.

## Nguyên nhân gốc
CI ghim v1.7.9. [Release notes v1.7.10](https://github.com/rhysd/actionlint/releases/tag/v1.7.10) ghi nhận hỗ trợ YAML anchors và aliases từ bản này. Local trước đó chỉ parse YAML và chạy ShellCheck trên file script nên bỏ sót shell nhúng.

## Cách sửa
Ghim [v1.7.12](https://github.com/rhysd/actionlint/releases/tag/v1.7.12) theo SHA-256 từng nền tảng. Bản này đọc được alias nhưng chưa biết ubuntu-26.04, nên khai báo riêng label trong .github/actionlint.yaml. Đổi biến lặp thành _ và dùng nháy kép với backtick đã escape trong summary.

## Phòng ngừa
Local và CI chạy cùng task actionlint, kiểm tra checksum cả khi có cache. Trên macOS arm64, task actionlint sạch và task deploy:lint đạt 144/144. Đã so sánh tên job và matrix inspect với HEAD. Chờ xác nhận CI Linux.

## Bài học
Kiểm tra workflow bằng đúng phiên bản parser và ShellCheck mà CI chạy.

## Liên kết
[D3-REPORT](../deployment/D3-REPORT.md) · [PM-016](PM-016-images-required-checks.md)

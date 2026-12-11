# PM-006 · Maven Central trả 429 trên CI

- **Ngày phát hiện:** 2026-12-10 · **Milestone:** M4.3 · **Mức độ:** Thấp · **Trạng thái:** Đã sửa (chạy lại); có phương án dự phòng
- **Phát hiện bằng:** Workflow `contracts` lỗi `Could not resolve io.micrometer:micrometer-registry-prometheus ... 429 Too Many Requests`

## Tóm tắt
CI không tải được dependency mới vì Maven Central giới hạn tốc độ.

## Ảnh hưởng
PR bị chặn tới khi chạy lại. Lần thứ hai gặp lỗi tải dependency (lần đầu: AWS SDK ở M1.4).

## Nguyên nhân gốc
Runner GitHub dùng chung IP nên dễ bị Maven Central giới hạn. Cache của `gradle/actions/setup-gradle` trên nhánh PR chỉ đọc cache của `main`; dependency mới thêm trong PR chưa có trong cache nên phải tải từ Maven Central.

## Cách sửa
Chạy lại phần lỗi (`gh run rerun --failed`). Sau khi merge, cache trên `main` có dependency nên các lần sau không phải tải lại.

## Phòng ngừa
Nếu lặp lại: khai báo mirror chính thức `https://maven-central.storage-download.googleapis.com/maven2/` trước `mavenCentral()` trong `settings.gradle.kts`; kiểm tra mọi workflow Gradle đều có `setup-gradle`.

## Bài học
Lỗi tải dependency trên CI thường là tạm thời. Phân biệt với lỗi thật (artifact không tồn tại) bằng cách kiểm tra artifact trên Maven Central trước khi sửa code.

## Liên kết
Nhánh `m4.3-observability`.

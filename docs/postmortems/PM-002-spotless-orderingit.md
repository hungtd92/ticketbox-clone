# PM-002 · Spotless sót ở `OrderingIT` sau M2.7

- **Ngày phát hiện:** 2026-12-08 · **Milestone:** M2.7 (gây ra), M2.8 (phát hiện) · **Mức độ:** Thấp · **Trạng thái:** Đã sửa
- **Phát hiện bằng:** `task lint` ở M2.8 báo lỗi thụt dòng tại `OrderingIT.java:214`

## Tóm tắt
Code đã merge vào `main` nhưng không qua kiểm tra định dạng. Lỗi chỉ lộ ra ở milestone sau, làm M2.8 bị chặn.

## Ảnh hưởng
Milestone sau phải xử lý việc không thuộc phạm vi; Codex dừng lại hỏi.

## Nguyên nhân gốc
- Ở M2.7, sau khi siết test "gọi theo lô", Codex chỉ chạy lại `task test:integration`, không chạy lại `task lint`.
- Workflow `backend.yml` không chạy Spotless, nên CI không bắt được.

## Cách sửa
- Chạy `./gradlew spotlessApply` cho file lỗi, commit riêng `style(test): ...`.
- Thêm bước kiểm tra định dạng vào `backend.yml`.

## Phòng ngừa
- Cuối mọi prompt giao việc: "Sửa bất kỳ file nào (kể cả chỉ sửa test) thì chạy lại task lint trước khi báo xong."
- CI chạy kiểm tra định dạng backend.

## Bài học
"Chỉ sửa test" vẫn là sửa code. Kiểm tra cục bộ và CI phải cùng một bộ, nếu không lỗi sẽ trượt qua CI và rơi vào người sau.

## Liên kết
Commit `style(test): apply spotless to OrderingIT and check formatting in CI`; Nhật ký M2.8.

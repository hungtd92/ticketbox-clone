# D2 · Kiểm tra image

## Local

Dùng Docker Desktop có Buildx, hadolint 2.14.0 trên PATH hoặc chạy `task deps` để tải và kiểm tra checksum vào `.cache/hadolint`, file `.env` dev và Compose project ticketbox. Dừng app dev đang chiếm cổng trước khi chạy. Mỗi lệnh run để container chạy nền và kiểm tra HTTP 200 cùng `X-App-Version` bằng HEAD. Thay đổi chưa commit vẫn mang SHA của HEAD.

```sh
task deploy:lint
task infra:up
task images:build
task images:run APP=backend
task images:run APP=mock-payment
task images:run APP=web
task images:run APP=checkin
```

Mở `/healthz` trên localhost với cổng lần lượt 8080, 8081, 3000, 3001. Xem response headers trong DevTools. Dừng container trong Docker Desktop trước khi chạy lại. Image dùng 10001:10001. Riêng backend dev chạy bằng UID/GID người dùng để đọc PEM 0600 từ bind mount chỉ đọc. Hai UI chỉ nhận biến công khai cần thiết từ .env. Thêm `JDK_JAVA_OPTIONS=-javaagent:/opt/otel.jar` lúc chạy Java để bật OTel và cấu hình OTLP endpoint tới collector có thể truy cập từ container.

## Trước merge và sau push

Chủ hạ tầng chạy `task tf:plan STACK=bootstrap` rồi review và apply policy bổ sung DescribeImages trước merge. Kiểm tra biến repository `AWS_ECR_PUSH_ROLE_ARN` trỏ đúng role push.

Trong Actions → Images → inspect, xem package, Installed Version và Fixed Version của từng CRITICAL. Nâng package hoặc cập nhật digest base, chạy lại CI. Tải artifact `sbom-<app>` để đối chiếu thành phần amd64. Lỗi tải DB hay thiếu quyền cũng chặn push.

Trong ECR private Singapore, kiểm tra cả bốn repo `vehub/<app>` có tag `sha-<7>`, hai nền linux/amd64 và linux/arm64, digest index khớp Summary của push. Chạy lại cùng SHA sẽ bỏ qua tag đã tồn tại. Nếu digest bất thường hoặc trùng tiền tố SHA, dừng promote và phát hành commit mới. Không xoá hay ghi đè tag.

[Lifecycle ECR](https://docs.aws.amazon.com/AmazonECR/latest/userguide/LifecyclePolicies.html) bảo vệ manifest con khi index còn tham chiếu. Giữ 20 tag mỗi repo. Manifest không tag quá một ngày tính từ lúc push có thể được dọn sau khi hết tham chiếu.

## Chi phí lưu trữ

Bản dev arm64 ngày 16/12/2026 có kích thước local 428,6 MB backend, 396,9 MB mock-payment, 305,8 MB web và 304,9 MB checkin. Giả sử amd64 tương đương và layer nén còn 40–65% dung lượng local, cả hai kiến trúc khoảng 1,15–1,87 GB mỗi bản trước khi tính layer dùng chung. Với [đơn giá tham khảo ECR private](https://aws.amazon.com/ecr/pricing/) 0,10 USD/GB-tháng, 20 bản hoàn toàn độc lập tương ứng 2,30–3,74 USD/tháng trong ngân sách tổng 15 USD. Nếu mỗi bản sau chỉ thêm 10% dung lượng, 20 bản khoảng 0,33–0,54 USD/tháng. Chưa gồm truyền dữ liệu ra VPS hay layer chờ dọn. Kiểm tra lại bằng số liệu billing sau khi push.

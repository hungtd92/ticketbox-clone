# PM-012 · Trivy chặn cả bốn image sau merge D2

- **Ngày phát hiện:** 2026-12-16 · **Milestone:** D2 · **Mức độ:** Thấp · **Trạng thái:** Đang sửa
- **Phát hiện bằng:** [Images trên main, 90abf5c](https://github.com/hungtd92/ticketbox-clone/actions/runs/49833897639)

## Tóm tắt
Trivy ghi nhận 18 phát hiện CRITICAL trên amd64, gồm 9 CVE khác nhau. Bốn job inspect đều thất bại. Job push phụ thuộc cả bốn nên không phát hành image lên ECR.

## Ảnh hưởng
Chặn phát hành D2. Cột ảnh hưởng dưới đây đánh giá cấu hình hiện tại. Phiên bản thư viện vẫn nằm trong dải bị cảnh báo kể cả khi ứng dụng không dùng tính năng liên quan.

| Image | Package và phiên bản | CVE | Bản vá cùng nhánh theo log hoặc OSS | Ảnh hưởng và bằng chứng |
|---|---|---|---|---|
| web, checkin | cross-spawn 7.0.6 | CVE-2026-137199 | 7.1.0 | Không áp dụng trên Linux. Lỗi liên quan batch Windows. Trivy trỏ tới bản trong npm ở /usr/local/lib/node_modules/npm/node_modules/cross-spawn. |
| backend, mock-payment | netty-handler 4.1.135.Final | CVE-2026-75595 | 4.1.137.Final | Không thấy SniHandler hay SslContext định tuyến TLS. HTTP server dùng Tomcat. |
| backend, mock-payment | tomcat-embed-core 10.1.55 | CVE-2026-55276 | 10.1.56 | Không bật logEffectiveWebXml hay dựa vào log này để kiểm tra phân quyền. |
| backend, mock-payment | tomcat-embed-core 10.1.55 | CVE-2026-65182 | 10.1.58 | Không thấy security-constraint trong web.xml hoặc @ServletSecurity. Phân quyền API ở Spring Security. |
| backend, mock-payment | tomcat-embed-core 10.1.55 | CVE-2026-65637 | 10.1.59 | Không cấu hình HTTP/2 với kiểm tra SNI chặt tại Tomcat. Bản 10.1.63 còn sửa trường hợp bổ sung CVE-2026-94232. |
| backend, mock-payment | tomcat-embed-core 10.1.55 | CVE-2026-65905 | 10.1.58 | Không dùng DIGEST authenticator của container. |
| backend, mock-payment | tomcat-embed-core 10.1.55 | CVE-2026-68525 | 10.1.58 | Không dùng FORM authenticator của container. |
| backend, mock-payment | spring-webmvc 6.2.19 | CVE-2026-47884 | 7.0.9 OSS | Không có XsltView, resolver hay mapping /** trả view ngầm. MockCheckout là RestController trả ResponseEntity với body HTML. |
| backend, mock-payment | spring-webmvc 6.2.19 | CVE-2026-47890 | 7.0.9 OSS | Không gửi view fragment qua SSE. Queue poll JSON. Không có jar spring-webflux trong danh sách package của log. |

## Nguyên nhân gốc
PR đỏ vẫn merge vì thiếu required checks. BOM của Boot 3.5.16 và npm trong base Node kéo theo bản cũ. Spring 6.2 đã hết hỗ trợ OSS, hai bản sửa 6.2.20 chỉ có cho Enterprise. Tomcat 10.1.58 không được phát hành chính thức.

## Cách sửa
Dùng Netty BOM 4.1.142.Final và đồng bộ Tomcat embedded 10.1.63. Hai image Next standalone chạy trực tiếp bằng Node. Stage runtime xoá npm, npx, Corepack và Yarn, loại luôn bản cross-spawn đi kèm npm. Trivy giữ CRITICAL, ignore-unfixed và exit-code 1. Chỉ miễn hai CVE Spring theo PURL spring-webmvc 6.2.19 đến 2027-02-28. Chờ xác nhận lại trên CI.

## Phòng ngừa
Chủ repo cần đặt required checks cho Images và Purchase E2E trước merge, bảo đảm check bắt buộc vẫn báo trạng thái cho PR không đổi đầu vào build. Rà lại ngoại lệ khi thêm view, SSE hoặc nâng Spring. CR-004 sau Phase D yêu cầu Boot 4 và Framework 7 trước demo prod.

Kiểm tra lại ở gốc repo, bao gồm cả code OpenAPI đã sinh khi có:
```sh
rg -in 'XsltView|ViewResolver|spring-webflux|ServerSentEvent|SseEmitter|text/event-stream|TEXT_EVENT_STREAM|FragmentsRendering|ModelAndView|@Controller\b|Mapping\(.*"/\*\*"' backend backend/contracts/build/generated/openapi api/openapi.yaml
rg -in 'SniHandler|SslContext|logEffectiveWebXml|security-constraint|@ServletSecurity|<auth-method>|server\.http2|server\.ssl' backend
```

## Bài học
Đối chiếu đường dẫn package trong image với lockfile và điều kiện khai thác do nhà cung cấp công bố trước khi chọn bản vá hoặc ngoại lệ.

## Liên kết
[Spring 47884](https://spring.io/security/cve-2026-47884/) · [Spring 47890](https://spring.io/security/cve-2026-47890/) · [Tomcat 10](https://tomcat.apache.org/security-10) · [Netty](https://github.com/advisories/GHSA-c4c3-7fpv-j4q5) · [cross-spawn](https://github.com/advisories/GHSA-ghv9-86vm-4v8m)

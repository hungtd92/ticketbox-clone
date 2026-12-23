# D3 · Staging k3s trên VPS

Ngày 23/12/2026 · Đang xác minh D3c · [Runbook](D3-RUNBOOK.md) · [CI/CD](CICD.md) · [ADR-014](../adr/ADR-014-staging-branch.md)

## Kết quả và bằng chứng

- **D3a** · VPS chạy k3s, cert-manager DNS-01, wildcard Let's Encrypt, Argo CD và ECR refresher qua OIDC. Nhật ký ngày 21/12 ghi nhận triển khai platform. D3c đổi chu kỳ reconcile sang 60 giây, jitter 0, chờ chủ VPS chạy lại 30-platform.sh.
- **D3b** · Hai chart, Secret SOPS + age qua KSOPS, ba Application cùng nhánh orphan gitops/staging. Flyway chạy PreSync. Chủ VPS xác nhận F1 mua vé, email QR qua Mailpit và ảnh. Hai mạng có hạn mức độc lập, A bị 429 vẫn bị chặn khi giả XFF, B còn dùng được. Đây là bằng chứng đường ingress do chủ VPS cung cấp, SSR được kiểm tra riêng dưới đây.
- **D3c** · Mã và kiểm tra local đã có. Chưa có run GitHub hay revision staging xác nhận bản mới. Không thêm tài nguyên AWS tính giờ.

## Luồng và quyền GITHUB_TOKEN

```text
PR → changes → inspect × 4 (Trivy amd64, SBOM)
main đổi app → inspect → node-native × 4 → push × 4 → promote-staging ┐
main đổi deploy nhưng không đổi app → changes → sync giữ tag        ├→ gitops/staging → Argo CD
                                                                    ┘
Images hoặc GitOps staging thành công → smoke đợi health → GET chỉ đọc
```

| Job | Quyền |
|---|---|
| changes/filter, inspect, Deploy lint, actionlint | contents read |
| node-native, push | contents read và id-token write cho role ECR trên main |
| promote-staging gọi sync, hoặc sync trực tiếp | contents write để checkout đầy đủ và push bằng bot |
| smoke | contents read và actions read để phân biệt sync skipped |

Images chỉ gắn tag sau build theo kiến trúc của từng app. Tag ECR đã tồn tại thì dùng lại. Bốn lượt push phải xanh trước promote. Push hỗn hợp bỏ qua sync trực tiếp và smoke tương ứng. PR kể cả fork không đi vào job ghi. Smoke chỉ nhận run push main cùng repo hoặc dispatch main, checkout mã main và không chạy artifact từ run trước. Push nhánh môi trường không khớp trigger ghi.

Cả hai đường ghi dùng nhóm gitops-staging, cancel-in-progress false. Runner lấy main mới nhất để tránh chép đè chart mới bằng snapshot cũ. SHA image lấy từ run Images. Chặn promote SHA tổ tiên khi nhận diện được tag mới hơn. Nếu remote tiến trong lúc push, runner fetch lại và trỏ nhánh local tạm về tip mới, chạy lại task tối đa ba lượt tổng cộng. Không force push. Nếu tip không đổi, lỗi push làm job đỏ ngay. Khi merge dồn dập cần kiểm tra run pending bị thay thế và đối chiếu tag cuối cùng. Không tự rollback.

## Quyết định XFF

Ingress chuyển /api trực tiếp tới backend. Check-in dùng URL tương đối trên trình duyệt, proxy Next chỉ bật mặc định ở dev. Web gọi catalog nội bộ qua catalog-api.ts. Trước D3c cả danh sách và chi tiết thiếu XFF, nên các lần gọi từ cùng pod chia sẻ hạn mức. Chuyển riêng chuỗi XFF từ next/headers trên từng request, không lấy IP từ tham số Server Action. Traefik phải chuẩn hoá header và NetworkPolicy giới hạn ingress. Backend đã tin CIDR pod 10.42.0.0/16 và ClientIpResolver đọc từ phải sang trái đến hop không tin cậy đầu tiên.

Danh sách dùng no-store. Chi tiết công khai dùng unstable_cache 60 giây theo backend và slug để tránh tạo cache theo IP. Chỉ lần gọi backend mới tính hạn mức. catalog-api.test.ts giả lập cache miss với hai chuỗi IP khác nhau và khi thiếu XFF, kiểm tra không chuyển cookie. ClientIpResolverTest kiểm tra ranh giới tin cậy. Cần kiểm tra lại SSR qua Traefik thật. D6 xem [mục 8](D3-RUNBOOK.md#8-d3c--kiểm-tra-sau-merge).

## Sự cố liên quan

| Hồ sơ | Bài học |
|---|---|
| [PM-012](../postmortems/PM-012-trivy-critical-images.md) | Giữ Trivy CRITICAL trước khi phát hành image |
| [PM-013](../postmortems/PM-013-checkin-turnstile-runtime.md) | Check-in cần cấu hình Turnstile ở runtime |
| [PM-014](../postmortems/PM-014-queue-reload.md) | Kiểm tra chuyển checkout khi reload phòng chờ |
| [PM-015](../postmortems/PM-015-contracts-platform-deps.md) | Tách tải công cụ platform khỏi Contracts |
| [PM-016](../postmortems/PM-016-images-required-checks.md) | Giữ bốn tên inspect trên mọi PR |
| [PM-017](../postmortems/PM-017-minio-images.md) | MinIO chuyển sang Chainguard, kiểm tra StatefulSet và PVC |

## Kiểm tra và việc còn lại

Local đạt lint FE, Buf, task lint, task test:unit (88 web, 17 check-in và Gradle), task deploy:lint 144/144, tf:fmt, tf:validate, task gen không tạo diff, ShellCheck, parse YAML, kiểm tra cú pháp mục 7.4 bằng Bash và zsh. Giả lập Git bị từ chối hai lần rồi thành công ở lần ba với và không TAG. Giả lập curl với catalog có ảnh, trống và bucket trả 200 bị từ chối.

[PM-018](../postmortems/PM-018-actionlint.md) · `task actionlint` v1.7.12 đã qua local trên macOS arm64. Chờ xác nhận lại Deploy lint trên GitHub. Sau merge ghi link run Images, GitOps staging, Staging smoke, SHA nguồn, revision Argo, kết quả thử deploy giữ tag và xác minh IP sau khi pod đổi địa chỉ. Smoke không gọi OTP, không ghi dữ liệu và không thay thế F1. Xử lý lỗi theo mục 7.6 của runbook.

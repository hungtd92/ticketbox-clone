# D3 · Staging k3s trên VPS

**Hoàn tất 23/12/2026** · [Runbook](D3-RUNBOOK.md) · [CI/CD](CICD.md) · [ADR-014](../adr/ADR-014-staging-branch.md)

## Kết quả và bằng chứng

- **D3a** · VPS chạy k3s, cert-manager DNS-01, wildcard Let's Encrypt, Argo CD và ECR refresher qua OIDC. Nhật ký ngày 21/12 ghi nhận triển khai platform. Chủ VPS đã chạy lại `30-platform.sh` ngày 23/12/2026 để áp dụng chu kỳ reconcile 60 giây, jitter 0.
- **D3b** · Hai chart, Secret SOPS + age qua KSOPS, ba Application cùng nhánh orphan gitops/staging. Flyway chạy PreSync. Chủ VPS xác nhận F1 mua vé, email QR qua Mailpit và ảnh. Hai mạng có hạn mức độc lập, A bị 429 vẫn bị chặn khi giả XFF, B còn dùng được. Đây là bằng chứng đường ingress do chủ VPS cung cấp, SSR được kiểm tra riêng dưới đây.
- **D3c** · Sau khi merge [PR #54](https://github.com/hungtd92/ticketbox-clone/pull/54), staging tự cập nhật qua Argo CD. Không thêm tài nguyên AWS tính giờ.

### Bằng chứng sau merge ngày 23/12/2026

| Bước | Kết quả |
|---|---|
| Nguồn | HEAD của `main` tại thời điểm triển khai là [`07aa5a5ece745cb8cd8f389a909e2f1b88691c42`](https://github.com/hungtd92/ticketbox-clone/commit/07aa5a5ece745cb8cd8f389a909e2f1b88691c42). |
| Build và promote | [Images #51262455723](https://github.com/hungtd92/ticketbox-clone/actions/runs/51262455723) thành công. |
| Nhánh môi trường | `github-actions[bot]` tạo [commit 017a9dd](https://github.com/hungtd92/ticketbox-clone/commit/017a9dd2c39519f41ab56315d3451fbc2019e21e) trên `gitops/staging`. Backend, mock-payment, web và check-in cùng tag `sha-07aa5a5`. |
| Phiên bản đang chạy | `/api/healthz` trên staging trả `X-App-Version: 07aa5a5ece745cb8cd8f389a909e2f1b88691c42`, khớp đầy đủ với SHA nguồn. |
| Kiểm tra sau triển khai | [Staging smoke #51263022995](https://github.com/hungtd92/ticketbox-clone/actions/runs/51263022995) được kích hoạt qua `workflow_run` và thành công. |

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

Danh sách dùng no-store. Chi tiết công khai dùng unstable_cache 60 giây theo backend và slug để tránh tạo cache theo IP. Chỉ lần gọi backend mới tính hạn mức. catalog-api.test.ts giả lập cache miss với hai chuỗi IP khác nhau và khi thiếu XFF, kiểm tra không chuyển cookie. ClientIpResolverTest kiểm tra ranh giới tin cậy. Khi pod Traefik đổi IP, lặp lại phép thử hai mạng và kiểm tra riêng đường SSR theo [runbook](D3-RUNBOOK.md#76-xác-minh-gỡ-lỗi-và-rollback).

## Sự cố liên quan

| Hồ sơ | Bài học |
|---|---|
| [PM-012](../postmortems/PM-012-trivy-critical-images.md) | Giữ Trivy CRITICAL trước khi phát hành image |
| [PM-013](../postmortems/PM-013-checkin-turnstile-runtime.md) | Check-in cần cấu hình Turnstile ở runtime |
| [PM-014](../postmortems/PM-014-queue-reload.md) | Kiểm tra chuyển checkout khi reload phòng chờ |
| [PM-015](../postmortems/PM-015-contracts-platform-deps.md) | Tách tải công cụ platform khỏi Contracts |
| [PM-016](../postmortems/PM-016-images-required-checks.md) | Giữ bốn tên inspect trên mọi PR |
| [PM-017](../postmortems/PM-017-minio-images.md) | MinIO chuyển sang Chainguard, kiểm tra StatefulSet và PVC |

## Kiểm tra local

Local đạt lint FE, Buf, task lint, task test:unit (88 web, 17 check-in và Gradle), task deploy:lint 144/144, tf:fmt, tf:validate, task gen không tạo diff, ShellCheck, parse YAML, kiểm tra cú pháp mục 7.4 bằng Bash và zsh. Giả lập Git bị từ chối hai lần rồi thành công ở lần ba với và không TAG. Giả lập curl với catalog có ảnh, trống và bucket trả 200 bị từ chối.

[PM-018](../postmortems/PM-018-actionlint.md) · `task actionlint` v1.7.12 đã qua local trên macOS arm64. Smoke chỉ đọc, không gọi OTP. F1 được kiểm tra riêng trên VPS.

## Giới hạn và việc chuyển tiếp

| Phạm vi | Việc chuyển tiếp |
|---|---|
| PostgreSQL staging · D7 | Thiết lập sao lưu định kỳ và kiểm thử khôi phục dữ liệu. |
| Observability · D9 | Thu thập log tập trung để tra cứu sự cố giữa các pod. |
| ECR · D6 | Hostname registry nằm ngoài Git, được thay khi bootstrap theo [mục 7.4](D3-RUNBOOK.md#74-bootstrap-argo-cd). Xem lại cách quản lý giá trị này khi triển khai prod. |
| Lưu trữ ảnh · D5 | Chuyển MinIO sang S3, đối chiếu object và thử đọc ghi trước khi ngừng MinIO. |
| Trusted proxies · D6 | Cập nhật cấu hình cho hai hop CloudFront → ALB. Kiểm tra XFF từ hai mạng và thử header giả qua cả hai hop. |
| Trivy · CR-004 | Hai ngoại lệ Spring trong [`.trivyignore.yaml`](../../.trivyignore.yaml) hết hạn **2027-02-28**. Nâng Spring Boot 4 và Framework 7, quét lại rồi gỡ ngoại lệ theo [CR-004](D2-REPORT.md). |
| Secret | Với khoá age PQ, mọi công cụ giải mã, kể cả SOPS và KSOPS trong Argo CD, cần dùng age ≥ 1.3. Kiểm tra cả phiên bản thư viện nhúng. |
| CI | Thêm `actionlint` vào required checks sau khi bảo đảm job báo trạng thái trên mọi PR, kể cả PR ngoài bộ lọc đường dẫn. |
| Rate limit | Có thể mở CR riêng để đánh giá chuyển sang GCRA. D3 giữ nguyên thuật toán hiện tại. |

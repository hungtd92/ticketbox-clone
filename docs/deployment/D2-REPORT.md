# D2 — Container và pipeline image: báo cáo hoàn thành

| | |
|---|---|
| Milestone | D2 · Container và pipeline image |
| Thời gian | 16/12/2026 – 21/12/2026 |
| Trạng thái | Hoàn tất |
| PR | #43 `d2-images`, `fix/d2-images-ci` |
| Liên quan | [ROADMAP](ROADMAP.md) · [CICD](CICD.md) · [D2-RUNBOOK](D2-RUNBOOK.md) · [D1-REPORT](D1-REPORT.md) · PM-012, PM-013 |

Không chứa Account ID, ARN hay giá trị bí mật.

## 1. Kết quả

Bốn image multi-arch (linux/amd64, linux/arm64) trên ECR, cùng tag build từ một commit:

| Repo ECR | Tag | Manifest |
|---|---|---|
| `vehub/backend` | `sha-26cd80c` | `application/vnd.oci.image.index.v1+json` |
| `vehub/mock-payment` | `sha-26cd80c` | `application/vnd.oci.image.index.v1+json` |
| `vehub/web` | `sha-26cd80c` | `application/vnd.oci.image.index.v1+json` |
| `vehub/checkin` | `sha-26cd80c` | `application/vnd.oci.image.index.v1+json` |

## 2. Dockerfile

| App | Runtime | Ghi chú |
|---|---|---|
| backend, mock-payment | Temurin 21 JRE | Stage build chạy trên `$BUILDPLATFORM` (jar không phụ thuộc kiến trúc); layered JAR; `MaxRAMPercentage=60`, `ExitOnOutOfMemoryError`; OTel agent có sẵn, mặc định tắt |
| web, checkin | Node 22 slim | Next.js standalone, `CMD node apps/<app>/server.js`; runtime đã gỡ npm, npx, corepack, yarn; cache ở `/tmp`; `compress: false` (nén giao cho ingress) |

Chung cho cả bốn:
- Base image ghim tag + digest; `.dockerignore` riêng từng app.
- `USER 10001:10001`; chạy được với root filesystem chỉ đọc.
- `ARG GIT_SHA` → nhãn OCI, biến `APP_VERSION`, header `X-App-Version`; `/healthz` trả SHA (dùng cho smoke ở D3).

## 3. Build một lần, chạy mọi môi trường

- Image web/checkin không nhúng giá trị theo môi trường lúc build.
- `NEXT_PUBLIC_TURNSTILE_*` → `WEB_TURNSTILE_MODE`, `WEB_TURNSTILE_SITE_KEY`, đọc lúc runtime qua server component.
- `API_BASE_URL` chuyển từ rewrites lúc build sang proxy runtime:

  | Môi trường | Định tuyến `/api/*`, `/.well-known/jwks.json` |
  |---|---|
  | Next dev | Proxy Next tự bật |
  | Docker local, Playwright | `LOCAL_API_PROXY=true` |
  | Staging, production | Proxy tắt; ingress chuyển thẳng tới backend |

- Proxy đã kiểm bằng HTTP thật: giữ nhiều `Set-Cookie`, gửi `X-Forwarded-For/Proto/Host`, không buffer SSE.

## 4. Pipeline `images.yml`

| Sự kiện | Việc |
|---|---|
| Pull request | Build amd64 → Trivy (CRITICAL, `ignore-unfixed`, exit 1, dùng `.trivyignore.yaml`) → SBOM CycloneDX làm artifact. Không dùng AWS |
| Push `main` | Như trên, sau đó OIDC `gha-ecr-push` → bỏ qua nếu tag `sha-<7>` đã có (ECR IMMUTABLE) → build + push amd64/arm64, `provenance=false`, `sbom=false` → ghi digest vào job summary |

- Action ghim theo commit SHA (gồm `trivy-action`); permissions tối thiểu; không access key tĩnh.
- Java build native; Node arm64 qua QEMU.
- Bootstrap: thêm `ecr:DescribeImages` cho `gha-ecr-push` (apply 0 add, 1 change).
- Lifecycle ECR giữ nguyên: manifest con còn được image index tham chiếu thì không bị expire.
- Chi phí ECR ước tính ~0,3–0,5 USD/tháng (tối đa ~2,3–3,7 USD nếu không chia sẻ layer).

## 5. Công cụ và CI khác

- Task: `images:build`, `images:run APP=`, `deploy:lint` (hadolint 2.14.0 tải vào `.cache/`, kiểm SHA-256).
- Backend, Frontend, E2E: job lọc paths ở đầu workflow — PR chỉ đổi docs/infra vẫn báo xanh nhưng bỏ qua bước nặng.
- Ruleset `main`: cấm xoá, cấm force push, bắt buộc PR và required status checks.

## 6. Sự cố

| # | Sự cố | Nguyên nhân | Xử lý |
|---|---|---|---|
| 1 | PR #43 đỏ vẫn merge được (PM-012) | Chưa có required checks | Bật ruleset `main` |
| 2 | Trivy chặn 4 image: 18 phát hiện CRITICAL, 9 CVE (PM-012) | Tomcat 10.1.55, Netty 4.1.135, cross-spawn trong npm của base image, spring-webmvc 6.2.19 | Nâng Tomcat 10.1.63, Netty 4.1.142 (override, ghi chú xoá khi lên Boot 4); gỡ npm khỏi runtime Node |
| 3 | CVE-2026-47884, CVE-2026-47890 (spring-webmvc 6.2.19) | Bản vá OSS chỉ có ở Framework 7.0.9; nhánh 6.2 hết bản vá OSS | Không bị ảnh hưởng (không XsltView, ViewResolver, webflux, SSE, mapping `/**` trả view — đã grep). Miễn theo PURL trong `.trivyignore.yaml`, hết hạn 2027-02-28. Thêm CR-004 nâng Spring Boot 4 |
| 4 | E2E F4 checkin offline hỏng sau D2 (PM-013) | Chuyển Turnstile sang runtime nhưng checkin thiếu provider → nút gửi OTP bị khoá | Thêm provider vào layout checkin; F4 3/3 |
| 5 | E2E F3 queue reload | Flaky có từ trước D1 | Chưa sửa — xem mục 8 |
| 6 | Nguy cơ `/api` qua proxy Next trên stg/prod | Rate limit theo IP gộp chung, cookie, SSE | Ingress route thẳng; TODO D3 cấu hình trusted proxies |

## 7. Bằng chứng hoàn thành

| # | Kiểm tra | Kết quả |
|---|---|---|
| 1 | `task lint`, `task deploy:lint` | ✅ |
| 2 | `task test:unit` (78 Java + 104 Vitest), `task test:integration` (99/99) | ✅ |
| 3 | `task images:build`, `task images:run` 4/4: `/healthz` 200, trả SHA | ✅ |
| 4 | Web `/`, checkin `/login`, `/api/healthz` qua proxy | ✅ 200 |
| 5 | E2E F4 3/3, proxy spec 1/1 | ✅ |
| 6 | PR CI: Images inspect 4/4 (Trivy) và các workflow khác | ✅ |
| 7 | Run `images.yml` trên `main` | ✅ success |
| 8 | ECR: 4 repo có `sha-26cd80c`, manifest image index multi-arch | ✅ |

## 8. Việc còn lại

- [ ] Sửa E2E F3 flaky (`queue.spec.ts:21`) ở nhánh `fix/e2e-f3-flaky` trước D3 — required checks sẽ chặn merge khi flaky.
- [ ] Đưa job Images vào required checks sau khi `images.yml` dùng job lọc paths thay vì `on.paths` (nếu chưa làm).
- [ ] D3: ingress route thẳng `/api`, `/.well-known/jwks.json`; bật gzip ở ingress; trusted proxies + chuẩn hoá `X-Forwarded-For` cho rate limit; `API_BASE_URL` (SSR) trỏ Service nội bộ backend.
- [ ] D3: k3s kéo image ECR không dùng IAM user.
- [ ] D3: bump tag `deploy/envs/staging` trong `images.yml`.
- [ ] CR-004: nâng Spring Boot 4 / Framework 7 trước demo production; xoá override Tomcat/Netty và ngoại lệ Trivy Spring (hạn 2027-02-28).

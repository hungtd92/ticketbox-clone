# ADR-014 · Mỗi môi trường dùng một nhánh GitOps

Chấp nhận · D3b · 2026-12-22

[Argo CD 3.6.7](https://github.com/argoproj/argo-cd/blob/v3.6.7/reposerver/repository/repository.go#L836-L852)
từ chối chart và `$values` ở hai revision khác nhau trong cùng repository.
Cả ba Application dùng một source `gitops/staging`. Mỗi lần render đọc chart,
values và tag ở cùng commit. Các Application đồng bộ độc lập.

Trong cùng repo, `gitops/staging` là nhánh orphan có lịch sử độc lập với main.
Lần đầu task tạo commit gốc không có cha. Mỗi lần có thay đổi tiếp theo tạo
commit nối tiếp trên nhánh này. Chỉ chứa `deploy/charts/**`, `deploy/argocd/**`
và `deploy/envs/staging/**` gồm cả `image-tags.yaml`. Dùng clone đủ lịch sử
(CI đặt `fetch-depth: 0`). Task dừng nếu phát hiện tổ tiên chung với main hoặc
file ngoài phạm vi.

Main quản lý `deploy/charts/**`, `deploy/envs/staging/**` (gồm bản mã SOPS)
và `deploy/argocd/**`. Chỉ task `gitops:sync-staging` cập nhật bản sao và
`deploy/envs/staging/image-tags.yaml`. Mỗi commit ghi `sync from main@<sha>`
và tag khi đổi. Người vận hành review và push riêng ở D3b. Khi cần rollback,
revert commit đồng bộ, sau đó sửa nguồn trên main trước lần đồng bộ tiếp theo.

D3c chạy cùng task khi main đổi `deploy/**` và sau khi push đủ bốn image.
Tuần tự hoá các lần ghi và bảo vệ nhánh vì repo-server có quyền giải mã.
D6 dùng `gitops/prod` qua `promote.yml` trong environment có người duyệt.

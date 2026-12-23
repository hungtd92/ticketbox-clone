# D3 · VPS staging

Chỉ chủ hạ tầng chạy các lệnh triển khai dưới đây. Dùng terminal riêng, không
ghi log phiên, chỉ lưu vps_ipv4 trong terraform.tfvars đã ignore. Không đưa giá trị thật vào Git.
Cần jq, AWS CLI, Terraform theo bootstrap, kubectl tương thích k3s trên máy cá nhân.
Xem [ADR-013](../adr/ADR-013-k3s-oidc.md). Xem [D3b](#7-d3b) để triển khai ứng dụng trên VPS đã chạy D3a.

## Phiên bản và quyền DNS-01

Đối chiếu ngày 21-12-2026. Dùng bản ổn định, bỏ qua RC và beta.

| Thành phần | Bản ghim và nguồn |
|---|---|
| k3s | [v1.37.4+k3s1](https://github.com/k3s-io/k3s/releases/tag/v1.37.4%2Bk3s1), [nhánh Kubernetes được hỗ trợ](https://kubernetes.io/releases/) |
| cert-manager | [v1.22.0](https://github.com/cert-manager/cert-manager/releases/tag/v1.22.0), [ma trận hỗ trợ](https://cert-manager.io/docs/releases/) |
| Argo CD | [chart 10.20.12](https://github.com/argoproj/argo-helm/releases/tag/argo-cd-10.20.12) mặc định app v3.6.6, ghim [app v3.6.7](https://github.com/argoproj/argo-cd/releases/tag/v3.6.7) theo [ma trận Kubernetes](https://argo-cd.readthedocs.io/en/stable/operator-manual/installation/#tested-versions) |
| Helm | [v4.3.3](https://github.com/helm/helm/releases/tag/v4.3.3), [chính sách hỗ trợ](https://helm.sh/docs/topics/version_skew/) |

Các bước cài k3s dành cho VPS mới. Nếu đã cài k3s 1.34, trước khi nâng lên 1.37
hãy sao lưu và [nâng tuần tự từng minor](https://docs.k3s.io/upgrades/manual)
qua 1.35 và 1.36. Sau mỗi bước kiểm tra node Ready, issuer và JWKS trước khi tiếp tục.

Role vps-cert-manager chỉ được đổi TXT có tên khớp `_acme-challenge.*` trong
zone lab. [Route 53](https://docs.aws.amazon.com/Route53/latest/DeveloperGuide/specifying-conditions-route53.html)
chuẩn hoá tên thành chữ thường, bỏ dấu chấm cuối, giữ nguyên dấu gạch dưới và gạch ngang.
Ví dụ wildcard lab dùng `_acme-challenge.lab.lukeiscoder.com`. Dấu sao trong
StringLike là wildcard IAM. Mọi record trong batch đều phải thoả cả hai điều kiện.

## 1. Snapshot và apply lần một

Tạo snapshot OVH, thử console cứu hộ và kiểm tra public key đăng nhập.
Chỉ cho phép TCP 22, 80, 443 ở firewall ngoài VPS, chặn 6443 và UDP 8472
cả IPv4/IPv6. Dùng máy Ubuntu 24.04 sạch, chưa có rule UFW mở rộng.
Kiểm tra tài khoản cho phép bucket policy công khai giới hạn hai object.
Nếu account-level Block Public Access cấm, dừng và báo chủ tài khoản, không hạ bảo vệ toàn tài khoản.

Máy cá nhân tại root repo. Dùng infra/terraform/staging/terraform.tfvars đã ignore,
quyền 600, đặt vps_ipv4 và oidc_provider_enabled = false cho lần đầu.
Biến VPS bên dưới chỉ dùng cho SSH/SCP, lấy từ cấu hình riêng của chủ VPS.
Dùng public zone lookup để tránh quyền đọc toàn state bootstrap. Backend dùng
chung bucket từ bootstrap/backend.hcl và key riêng staging/terraform.tfstate.
Kiểm tra đúng account và phạm vi zone lab. Plan chứa dữ liệu nhạy cảm kể cả biến
sensitive. Dùng thư mục tạm riêng ngoài repo, không chia sẻ file hoặc output.
Giữ nguyên terminal và các biến D, plans, AWS_PROFILE. Đọc terraform show trước
mỗi apply. [Apply file plan đã lưu](https://developer.hashicorp.com/terraform/cli/commands/apply)
không hỏi xác nhận thêm. Nếu có lỗi, thay đổi input, state hoặc cấu hình, dừng và tạo plan mới.
Không dùng lại file đã apply.

```bash
umask 077
D=infra/terraform/staging
plans=$(mktemp -d /tmp/vehub-plans.XXXXXXXX)
git check-ignore "$D/terraform.tfvars"
aws sso login --profile vehub-readonly
aws sso login --profile vehub-admin
task tf:init STACK=staging
export AWS_PROFILE=vehub-admin
terraform -chdir="$D" plan -var-file=terraform.tfvars -out="$plans/dns.tfplan"
terraform -chdir="$D" show "$plans/dns.tfplan"
```

Chỉ tiếp tục nếu thêm 6 tài nguyên dự kiến, không sửa hoặc xoá.

```bash
terraform -chdir="$D" apply "$plans/dns.tfplan" && unlink "$plans/dns.tfplan"
bucket=$(terraform -chdir="$D" output -raw bucket_name)
issuer=$(terraform -chdir="$D" output -raw issuer_url)
printf '%s\n' "$issuer"
```

Lần đầu dự kiến 6 tài nguyên gồm bucket, public access block, policy và 3 A record.
Chỉ đặt false cho bootstrap mới. Sau lần hai giữ true trong file đã ignore. Task tf:plan chỉ xem trước và không tạo file để apply.

## 2. VPS và k3s

Chuyển thư mục infra/vps đã review và một public key qua tài khoản OVH ban đầu.
Không chuyển private key. Ví dụ trên laptop và sau đó trong phiên SSH đầu tiên.

```bash
scp -r infra/vps "$BOOT_USER@$VPS:vps-bootstrap"
scp "$DEPLOY_PUBLIC_KEY" "$BOOT_USER@$VPS:deploy.pub"
ssh "$BOOT_USER@$VPS"
```

```bash
sudo mkdir -p /opt/vehub
sudo cp -R ~/vps-bootstrap/. /opt/vehub/
sudo chown -R root:root /opt/vehub
sudo chmod -R go-w /opt/vehub
sudo DEPLOY_PUBLIC_KEY="$HOME/deploy.pub" /opt/vehub/10-harden.sh
```

**Giữ phiên đầu**, thử `ssh deploy@"$VPS"` và `sudo -v` ở terminal thứ hai.
Kiểm tra `sudo ufw status numbered`, `sudo fail2ban-client status sshd`, `swapon --show`.
Trong phiên deploy nhập issuer vừa lấy, kiểm tra đúng bucket.

```bash
read -r ISSUER_URL
sudo ISSUER_URL="$ISSUER_URL" /opt/vehub/20-k3s.sh
sudo k3s secrets-encrypt status
sudo k3s kubectl get --raw /openid/v1/jwks > ~/jwks
sudo k3s kubectl get --raw /.well-known/openid-configuration > ~/openid-configuration
```

## 3. Công bố discovery và bật IAM

Trên laptop trong phiên bước 1, kiểm tra chỉ có public key. Không đưa khoá ký của k3s lên S3.

```bash
work=$(mktemp -d)
scp "deploy@$VPS:jwks" "deploy@$VPS:openid-configuration" "$work/"
jq -e '.keys | length > 0 and all(.[]; .kty == "RSA" and .n and .e and (has("d")|not))' "$work/jwks"
jq -e --arg i "$issuer" '.issuer==$i and .jwks_uri==($i+"/jwks")' "$work/openid-configuration"
aws s3 cp "$work/jwks" "s3://$bucket/jwks" --content-type application/json
aws s3 cp "$work/openid-configuration" "s3://$bucket/.well-known/openid-configuration" --content-type application/json
curl -fsS "$issuer/jwks" | cmp - "$work/jwks"
curl -fsS "$issuer/.well-known/openid-configuration" | cmp - "$work/openid-configuration"
curl -sS -o /dev/null -w '%{http_code}\n' "$issuer/"
```

Dừng nếu kiểm tra lỗi hoặc list bucket không trả 403. Khi xoay khoá giữ cả public key
cũ và mới đến khi token cũ hết hạn. Kiểm tra kid trước khi tháo khoá cũ.

```bash
# Đổi oidc_provider_enabled thành true trong file đã ignore
"${EDITOR:-vi}" "$D/terraform.tfvars"
terraform -chdir="$D" plan -var-file=terraform.tfvars -out="$plans/oidc.tfplan"
terraform -chdir="$D" show "$plans/oidc.tfplan"
```

Kiểm tra 5 tài nguyên IAM, điều kiện TXT, aud và sub. Không thay đổi bucket hoặc bản ghi DNS.

```bash
terraform -chdir="$D" apply "$plans/oidc.tfplan" && unlink "$plans/oidc.tfplan"
terraform -chdir="$D" output -json role_arns
```

Dự kiến thêm 1 provider, 2 role và 2 inline policy. Không dùng deploy key cho GitHub public.

## 4. Platform trên VPS

Với bộ values từ D3b, tạo trước namespace argocd và Secret sops-age theo mục 7.3
nếu dựng mới. Không có Secret này thì repo-server sẽ chờ mount và Helm có thể timeout.

Trong phiên deploy dùng Bash. Nhập lần lượt ARN vps-cert-manager, ARN vps-ecr-pull và email ACME.
Giữ biến ngoài repo. Chỉ chuyển production sau khi staging đã Ready.

```bash
read -r CERT_ROLE_ARN
read -r ECR_ROLE_ARN
read -r ACME_EMAIL
export CERT_ROLE_ARN ECR_ROLE_ARN ACME_EMAIL
export ACME_ENV=staging
sudo --preserve-env=CERT_ROLE_ARN,ECR_ROLE_ARN,ACME_EMAIL,ACME_ENV /opt/vehub/30-platform.sh
sudo kubectl get clusterissuers
sudo kubectl -n vehub-stg wait --for=condition=Ready certificate/lab-wildcard --timeout=10m
sudo kubectl -n vehub-stg get jobs,cronjobs
sudo kubectl -n vehub-stg get secret ecr-pull -o jsonpath='{.data.\.dockerconfigjson}' | base64 -d | jq -e '.auths | length==1'
sudo kubectl -n argocd get pods,svc
sudo kubectl -n kube-system get svc traefik -o jsonpath='{.spec.externalTrafficPolicy}'
sudo kubectl top pods -A
```

Sau kiểm tra, đặt `export ACME_ENV=production`, chạy lại lệnh sudo 30-platform và chờ cấp lại.
Xác minh issuer thực tế trên chứng chỉ, tránh đọc nhầm Ready cũ.

```bash
sudo kubectl -n vehub-stg get secret lab-wildcard-tls -o jsonpath='{.data.tls\.crt}' | base64 -d | openssl x509 -noout -issuer -dates -ext subjectAltName
```

RBAC không giới hạn được create theo resourceNames ([Kubernetes](https://kubernetes.io/docs/reference/access-authn-authz/rbac/#referring-to-resources)).
Script tạo Secret rỗng nếu thiếu, Job chỉ get/patch đúng ecr-pull. AWS CLI và Python
chạy tuần tự với token riêng. Kiểm tra lần refresh tiếp theo sau 6 giờ.
Không gán quyền tạo pod hay TokenRequest cho người không tin cậy trong hai namespace.

## 5. Tunnel quản trị

Trên laptop tạo file tạm quyền 600 ngoài repo. Lệnh SSH cấp TTY để sudo hỏi mật khẩu,
sau đó chuyển file qua SCP và xoá bản tạm trên VPS. Đây là quyền admin, xoá file sau phiên.
Giữ tunnel ở terminal này.

```bash
umask 077
mkdir -p "$HOME/.kube"
export KUBECONFIG=$(mktemp "$HOME/.kube/vehub-stg.XXXXXXXX")
ssh -t "deploy@$VPS" 'sudo install -o deploy -m 600 /etc/rancher/k3s/k3s.yaml "$HOME/.vehub-kubeconfig"'
scp "deploy@$VPS:.vehub-kubeconfig" "$KUBECONFIG"
ssh "deploy@$VPS" 'unlink "$HOME/.vehub-kubeconfig"'
kubectl config get-clusters
printf '%s\n' "$KUBECONFIG"
ssh -N -L 127.0.0.1:16443:127.0.0.1:6443 "deploy@$VPS"
```

Trong terminal khác, với file kubeconfig đã chuyển an toàn.

```bash
read -r KUBECONFIG  # nhập đường dẫn tạm vừa in
export KUBECONFIG
chmod 600 "$KUBECONFIG"
kubectl config set-cluster default --server=https://127.0.0.1:16443
kubectl get nodes
kubectl -n argocd port-forward svc/argocd-server 8443:443 --address 127.0.0.1
```

Mở https://127.0.0.1:8443, xác minh chứng chỉ local, lấy mật khẩu admin lần đầu
từ Secret argocd-initial-admin-secret trong phiên riêng và đổi ngay. Không mở ingress Argo.

Có thể lưu hai alias SSH trong ~/.ssh/config riêng của laptop. Cả hai dùng
HostName của VPS, User deploy, ExitOnForwardFailure yes và SessionType none.
Đặt LocalForward cho vehub-k8s là `127.0.0.1:16443 127.0.0.1:6443`.
Với vehub-argocd đặt `127.0.0.1:8443 127.0.0.1:8443` khi port-forward
Argo chạy trên loopback VPS. Nếu chạy port-forward Argo trên laptop như trên,
chỉ mở `ssh vehub-k8s`. Không chiếm cổng 8443 hai lần.

Trong mỗi terminal đã export KUBECONFIG tạm, khai báo alias rồi chạy từng
port-forward ở terminal riêng. Khi mất kết nối, kiểm tra tunnel và file
kubeconfig trước. Không mở các port này ra Internet.

```bash
alias kstg='kubectl --kubeconfig="${KUBECONFIG:?}" -n vehub-stg'
```

```bash
kstg port-forward --address 127.0.0.1 svc/postgres 15432:5432
kstg port-forward --address 127.0.0.1 svc/mailpit 8025:8025
```

## 6. Dung lượng, gỡ lỗi và rollback

| Thành phần thường trực | CPU request | MiB request / limit |
|---|---:|---:|
| Traefik | 50m | 64 / 192 |
| cert-manager, webhook, CA | 80m | 128 / 384 |
| Argo controller, server, repo, Redis | 220m | 384 / 928 |
| Tổng | 350m | 576 / 1504 |

Job ECR thêm tối đa 256 MiB theo limit. Dự trù k3s, DNS, metrics và ServiceLB
khoảng 700–1000 MiB ngoài request trên, mục tiêu thường trực dưới 2 GB.
Đây là dự toán, không phải trần toàn VPS. Đo cả systemd-cgtop và kubectl top sau cài.
Kiểm tra pod tạo trước LimitRange và tạo lại từng pod có controller nếu thiếu tài nguyên.

- SSH lỗi thì giữ phiên cũ hoặc dùng console OVH, khôi phục cấu hình SSH, chạy sshd -t trước reload. Không đổi cổng.
- Node lỗi thì xem `sudo journalctl -u k3s -n 100`, kiểm tra swap, firewall CNI, issuer và đồng hồ.
- InvalidIdentityToken thì đối chiếu discovery, kid, sub, aud và quyền đọc HTTPS. Không in JWT. Nếu Secret mất, chạy lại bước 4.
- DNS-01 lỗi thì xem `sudo kubectl -n vehub-stg describe challenges`, delegation lab và quyền role. Không sửa DNS gốc.
- Helm lỗi thì dùng `sudo helm -n argocd history argocd` và `sudo helm -n argocd rollback argocd "$REV"` với revision tốt. Làm tương tự cho cert-manager, kiểm tra tương thích CRD trước khi hạ phiên bản.
- Phục hồi máy bằng snapshot OVH nếu cần. Đối chiếu lại JWKS và credential sau restore.
- Khi rollback ở phiên mới, đặt lại D, AWS_PROFILE và thư mục plans riêng như bước 1. Đọc lại bucket từ output của staging.
- Tháo lab vĩnh viễn sau khi dừng workload, sao lưu và kiểm tra đúng bucket staging. Gỡ trust trước khi xoá bucket để tránh tái sử dụng tên issuer. Không destroy bootstrap.

```bash
terraform -chdir="$D" plan -var-file=terraform.tfvars -var=oidc_provider_enabled=false -out="$plans/revoke.tfplan"
terraform -chdir="$D" show "$plans/revoke.tfplan"
```

Chỉ tiếp tục nếu gỡ đúng provider, hai role và hai policy của VPS.

```bash
terraform -chdir="$D" apply "$plans/revoke.tfplan" && unlink "$plans/revoke.tfplan"
aws s3 rm "s3://$bucket/.well-known/openid-configuration"
aws s3 rm "s3://$bucket/jwks"
terraform -chdir="$D" plan -destroy -var-file=terraform.tfvars -var=oidc_provider_enabled=false -out="$plans/destroy.tfplan"
terraform -chdir="$D" show "$plans/destroy.tfplan"
```

Kiểm tra chỉ xoá phần còn lại của stack staging.

```bash
terraform -chdir="$D" apply "$plans/destroy.tfplan" && unlink "$plans/destroy.tfplan"
```

## 7. D3b

Thứ tự dưới đây dành cho chủ hạ tầng. Dùng Bash, tắt xtrace, giữ phiên riêng.
Các lệnh không yêu cầu thay DNS hay thay Terraform. Ba host đã có từ D3a.
Không đưa nội dung Secret, email, thông tin VPS, Account ID hoặc kubeconfig vào Git,
ảnh chụp, log CI hay issue. Tất cả lệnh kubectl bên dưới dùng đúng cluster staging
qua tunnel mục 5. Không mở cổng quản trị ra Internet.

### 7.1 Chuẩn bị Secret trên laptop

Cần Git có `worktree add --orphan` (đã đối chiếu CLI Git 2.47), rsync, Python 3,
OpenSSL hỗ trợ Ed25519, envsubst, SOPS hỗ trợ age PQ (đã thử mã hoá mẫu bằng
3.13.3) và age. Giữ private key tương ứng với recipient trong `.sops.yaml`
ở file riêng ngoài repo, quyền 600, chỉ chứa identity staging. Sao lưu an toàn.
Không sinh lại nếu đã có dữ liệu trên PVC.

```bash
set +x
umask 077
task stg:secrets:init
task deploy:lint
git add -- deploy/envs/staging/secrets/secrets.enc.yaml
```

Chỉ chạy init lần đầu. Task tạo hai cặp Ed25519, credential ngẫu nhiên, HMAC
và [khoá test Turnstile](https://developers.cloudflare.com/turnstile/troubleshooting/testing/).
Các file tạm trong mktemp được dọn bằng trap. Task từ chối ghi đè. Review để
chắc chắn mọi giá trị data là ENC và có khối sops trước khi đưa bản mã vào PR
main. Không commit private key age. Bảo vệ cả main và gitops/staging, giới hạn
quyền sửa Application do [KSOPS](https://github.com/viaduct-ai/kustomize-sops#argo-cd-integration)
chạy plugin exec trong repo-server. Không cho repo-server chạy nguồn PR tuỳ ý.

### 7.2 Đồng bộ nhánh môi trường

Sau khi merge D3b và bản mã, kiểm tra workflow Images đã push cùng tag vào
cả bốn repo. Dùng SHA commit build có hỗ trợ `--migrate-only`. Không dùng
tag D2 trong file ví dụ vì backend cũ sẽ chạy server thay cho Job.

```bash
git switch main
git fetch origin --prune
git merge --ff-only origin/main
git status --short
read -r TAG  # nhập sha- và 7 ký tự hex từ run Images
task gitops:sync-staging TAG="$TAG"
git show --stat gitops/staging
git ls-tree -r --name-only gitops/staging
git push origin gitops/staging
```

Trong cùng repo, `gitops/staging` là nhánh orphan có lịch sử độc lập với main.
Lần đầu task tạo commit gốc không có cha. Mỗi lần có thay đổi tiếp theo tạo
commit nối tiếp trên nhánh này. Chỉ chứa `deploy/charts/**`, `deploy/argocd/**`
và `deploy/envs/staging/**` gồm cả `image-tags.yaml`. Dùng clone đủ lịch sử
(CI đặt `fetch-depth: 0`). Task dừng nếu phát hiện tổ tiên chung với main hoặc
file ngoài phạm vi.

Chạy từ main sạch. Với clone chỉ fetch main, fetch thêm nhánh staging nếu đã tồn tại.
Task tạo worktree tạm, tạo nhánh orphan ở lần đầu, fast-forward nhánh local nếu
đã có remote, dừng nếu lịch sử phân kỳ. Review trước khi chạy lệnh push cuối.
Lần sau chỉ đổi deploy thì fetch lại và chạy `task gitops:sync-staging` không TAG.
Task lấy ba cây thư mục từ commit HEAD, không lấy thay đổi chưa commit.
Rsync xoá file thừa đúng phạm vi và bảo toàn `deploy/envs/staging/image-tags.yaml`
khi không truyền TAG. Không sửa tay nhánh. Xem [ADR-014](../adr/ADR-014-staging-branch.md).

### 7.3 Cài KSOPS và nạp age key

Trên laptop, mở tunnel theo mục 5. Nếu cài mới, tạo namespace argocd trước.
Trên VPS D3a đã có namespace này. Dùng file identity ở mục 7.1, không dán khoá
vào terminal. Nếu Secret đã có, xác nhận đúng identity trước khi quyết định xoay khoá.

```bash
kubectl config current-context
kubectl get nodes
kubectl get namespace argocd || kubectl create namespace argocd
read -r AGE_FILE
kubectl -n argocd create secret generic sops-age --from-file=keys.txt="$AGE_FILE"
scp infra/vps/platform/argo.values.yaml "deploy@$VPS:argo.values.yaml"
ssh -t "deploy@$VPS"
```

Trong phiên SSH, nhập biến như mục 4, giữ issuer production đang chạy.

```bash
sudo install -m 644 "$HOME/argo.values.yaml" /opt/vehub/platform/argo.values.yaml
read -r CERT_ROLE_ARN
read -r ECR_ROLE_ARN
read -r ACME_EMAIL
export CERT_ROLE_ARN ECR_ROLE_ARN ACME_EMAIL ACME_ENV=production
sudo --preserve-env=CERT_ROLE_ARN,ECR_ROLE_ARN,ACME_EMAIL,ACME_ENV /opt/vehub/30-platform.sh
exit
```

### 7.4 Bootstrap Argo CD

Trên laptop, dùng phiên SSO vehub-readonly và kubeconfig tạm ở mục 5.
Chạy từng khối riêng trong cùng phiên Bash 3.2 hoặc zsh. STS lấy Account ID tại máy quản trị. Dùng bản manifest từ commit
vừa push. Không chạy `kubectl apply -f deploy/argocd` trực tiếp vì còn biến registry.

```bash
set -eo pipefail
kubectl -n argocd rollout status deployment/argocd-repo-server --timeout=5m
kubectl -n vehub-stg get secret lab-wildcard-tls ecr-pull
kubectl -n vehub-stg get middleware compress
account=$(aws sts get-caller-identity --profile vehub-readonly --query Account --output text)
printf '%s\n' "$account" | grep -Eq '^[0-9]{12}$' || exit 1
export ECR_REGISTRY="${account}.dkr.ecr.ap-southeast-1.amazonaws.com"
git fetch origin gitops/staging
revision=$(git rev-parse origin/gitops/staging)
```

Khai báo hai hàm trước.

```bash
apply_staging_manifest() {
  git show "$revision:deploy/argocd/$1.yaml" |
    envsubst '${ECR_REGISTRY}' | kubectl apply -f -
}
wait_staging_app() {
  for attempt in {1..120}; do
    state=$(kubectl -n argocd get application "$1" -o jsonpath='{.status.sync.revision} {.status.sync.status} {.status.health.status} {.status.operationState.phase}')
    if [[ "$state" == "$revision Synced Healthy Succeeded" ]]; then return 0; fi
    sleep 5
  done
  kubectl -n argocd get applications
  return 1
}
```

Sau khi shell nhận đủ hai hàm, áp dụng theo thứ tự sau.

```bash
apply_staging_manifest project
apply_staging_manifest ticketbox-deps
apply_staging_manifest ticketbox-secrets
wait_staging_app ticketbox-secrets
wait_staging_app ticketbox-deps
apply_staging_manifest ticketbox
wait_staging_app ticketbox
kubectl -n argocd get applications
kubectl -n vehub-stg get pods,svc,ingress,ingressroute,networkpolicy,pvc,jobs
kubectl -n vehub-stg get endpointslices
```

Các wave 0, 1, 2 ghi nhận thứ tự mong muốn. Ba Application độc lập không tự
chờ nhau. Tạo ngay secrets sau deps vì StatefulSet cần Secret ticketbox. Job
bucket-init PostSync phải thành công trước lần triển khai app đầu. Job
ticketbox-migrate PreSync chỉ chạy Flyway. Hai Job dùng BeforeHookCreation.
Khi đổi chính các manifest bootstrap trên main, đồng bộ rồi áp dụng lại mục
7.4. Thay đổi chart, tag và bản mã được Argo CD tự kéo. Với secret đọc qua env
cần rollout workload sau khi đã xoay credential tại dịch vụ tương ứng.

### 7.5 Mailpit, dữ liệu thử và F1

Không bật dev, loadtest, fake Turnstile hay endpoint test. Seed dev có tài khoản
quản trị cố định nên staging dùng UI. Mailpit giữ toàn bộ OTP. Trong một terminal
riêng có cùng kubeconfig tạm, giữ tunnel mục 5 và chạy lệnh sau.

```bash
kubectl -n vehub-stg port-forward --address 127.0.0.1 svc/mailpit 8025:8025
```

Mở http://127.0.0.1:8025. Dùng ba hộp thư thử khác nhau và ba phiên trình duyệt
riêng. Không dùng thông tin người thật.

1. Đăng nhập qua OTP ở https://vehub-stg.lab.lukeiscoder.com/login bằng tài khoản
   quản trị thử. Nếu database mới hoàn toàn, chủ hạ tầng cấp role một lần cho
   chính UUID vừa xác nhận trong phiên của mình. Không nâng quyền theo địa chỉ
   do người khác cung cấp. Bỏ qua nếu đã có admin.

```bash
kubectl -n vehub-stg exec -it postgres-0 -- psql -U ticketbox -d ticketbox -v ON_ERROR_STOP=1
```

```sql
\prompt 'UUID tài khoản thử vừa xác nhận: ' admin_id
UPDATE app.users SET role = 'admin'
WHERE id = :'admin_id'::uuid AND role = 'buyer'
  AND NOT EXISTS (SELECT 1 FROM app.users WHERE role = 'admin')
RETURNING id, role;
\q
```

2. Đăng nhập lại admin để nhận role mới. Tài khoản thứ hai vào `/org/profile`
   đăng ký BTC, admin duyệt ở `/admin/organizers`.
3. BTC mở `/org/events/new`, tạo sự kiện, tải ảnh PNG, thêm địa điểm, suất diễn
   tương lai, thời gian bán bao gồm hiện tại, tắt hàng chờ và thêm hạng vé GA có
   tồn kho. Gửi duyệt. Admin duyệt ở `/admin/events`.
4. Buyer vào trang chủ, chọn sự kiện, nhận OTP qua Mailpit, chọn vé và giữ chỗ.
   Thanh toán thành công tại host vehub-pay-stg. Xác nhận quay lại trang kết quả,
   đơn paid, vé có QR trong `/me/tickets` và email trong Mailpit. Kiểm tra chỉ
   phát hành một lần. Xem `/login` trên host vehub-checkin-stg.
5. Trong Network kiểm tra coverUrl là HTTPS cùng host, không chứa endpoint nội bộ.
   GET và HEAD thành công. Kiểm tra bucket bằng quyền quản trị riêng nếu cần,
   policy chỉ có GetObject trên `covers/event-covers/*`. Không thử ghi đè ảnh.
   Khi nhập dữ liệu cũ từ dev, UUID trần vẫn trỏ tới object cũ trên dev. Cần
   sao chép object sang prefix mới và cập nhật key tương ứng trước khi chuyển
   dữ liệu đó lên staging. Tạo lại chỉ mục tìm kiếm sau khi chuyển.

### 7.6 Xác minh, gỡ lỗi và rollback

```bash
for host in vehub-stg vehub-checkin-stg vehub-pay-stg; do
  curl -fsS -D - -o /dev/null "https://$host.lab.lukeiscoder.com/healthz" | grep -i '^x-app-version:'
done
for host in vehub-stg vehub-checkin-stg; do
  curl -fsS -D - -o /dev/null "https://$host.lab.lukeiscoder.com/api/healthz" | grep -i '^x-app-version:'
done
curl -fsS -o /dev/null https://vehub-stg.lab.lukeiscoder.com/.well-known/jwks.json
kubectl -n vehub-stg get events --sort-by=.lastTimestamp
kubectl -n vehub-stg top pods
```

So sánh bảy ký tự đầu của SHA với tag. Xác minh 8090 không có trong Service.
Từ hai mạng độc lập thử hạn mức OTP với dữ liệu thử. Client A đạt 429, đổi
X-Forwarded-For giả vẫn bị chặn, B có hạn mức riêng. Lặp lại sau khi pod
Traefik đổi IP. Kiểm tra externalTrafficPolicy Local, CIDR pod và cấu hình
forwardedHeaders của Traefik nếu kết quả khác. Không bật insecure.

| Dấu hiệu | Kiểm tra |
|---|---|
| Sync kẹt Waiting for health | Xem event, hook và revision. Khi đã hiểu nguyên nhân và chắc chắn không ngắt migration đang ghi, chọn Terminate operation trong Argo CD, sửa nguồn rồi Refresh và Sync revision mới. |
| UI ẩn pod hoặc log | Kiểm tra namespaceResourceWhitelist của AppProject vehub gồm ReplicaSet, Pod, PVC, ControllerRevision, EndpointSlice. Áp dụng lại project theo 7.4 rồi kiểm tra RBAC logs. |
| ComparisonError | Đúng revision, đủ bản mã và tag, init install-ksops, mount keys.txt đọc được, recipient khớp. Không in Secret hay manifest đã giải mã. |
| ImagePullBackOff | Tag có ở cả 4 repo, registry đã thay, CronJob ecr-refresher thành công, kiến trúc node khớp image. Mailpit đang ghim amd64. |
| Pending hoặc CreateContainerConfigError | Xem PVC local-path, dung lượng đĩa, Secret ticketbox, rollout sau khi secrets sync. Không xoá PVC để sửa lỗi credential. |
| PreSync lỗi | Xem trạng thái job/ticketbox-migrate và log riêng, kiểm tra PostgreSQL, migration và tag backend. Không in thông tin kết nối. |
| MinIO ImagePullBackOff | Đối chiếu revision gitops/staging, digest Chainguard và event pull. Sau sync chờ minio-0 Ready và bucket-init Complete. Nếu pod vẫn đang ghim image Quay, xem mục phục hồi dưới đây. |
| 403 ảnh | Kiểm tra bucket-init, prefix /covers, key event-covers và policy anonymous. |
| 502 hoặc timeout | Kiểm tra selector Traefik trong kube-system, EndpointSlice, readiness và NetworkPolicy của từng cổng. |

**Phục hồi MinIO sau khi thay image ([PM-017](../postmortems/PM-017-minio-images.md)).** Sau merge, dùng mục 7.2 không truyền
TAG để giữ nguyên bốn image ứng dụng. Khi Argo đã sync, kiểm tra trên VPS.

```bash
kubectl -n vehub-stg get sts/minio pod/minio-0 -o custom-columns='NAME:.metadata.name,DESIRED:.spec.template.spec.containers[0].image,CURRENT:.spec.containers[0].image'
kubectl -n vehub-stg rollout status sts/minio --timeout=5m
kubectl -n vehub-stg get job/bucket-init
```

Nếu StatefulSet đã có digest mới nhưng pod cũ vẫn kẹt pull Quay, chủ VPS
kiểm tra PVC Bound và không có tác vụ ghi trước khi thay riêng pod bằng
`kubectl -n vehub-stg delete pod minio-0`. Đợi controller tạo lại pod và
kiểm tra PostSync. Không xoá PVC. Nếu có lỗi quyền, kiểm tra mount /data và
quyền ghi cho UID/GID 65532 trên volume thực. [fsGroup chỉ áp dụng khi driver
hỗ trợ](https://kubernetes.io/docs/tasks/configure-pod-container/security-context/).
Không tự động đổi chủ dữ liệu cũ hoặc chạy container root. Sau đó thử upload,
GET và HEAD ảnh theo mục 7.5.

Rollback bằng git revert trên gitops/staging trong worktree riêng. Tạm dừng merge main và chờ các job ghi staging kết thúc. Chọn commit sync cần hoàn tác sau khi
review, kiểm tra tương thích schema và credential. Không revert lần bootstrap
vì prune có thể xoá workload. Không chạy đồng bộ lại cho tới khi sửa main.

```bash
git fetch origin
git worktree add --detach ../vehub-stg-rollback origin/gitops/staging
git -C ../vehub-stg-rollback log -5 --oneline
```

Đặt BAD_SYNC bằng SHA vừa review trong cùng terminal.

```bash
: "${BAD_SYNC:?}"
git -C ../vehub-stg-rollback revert "$BAD_SYNC"
git -C ../vehub-stg-rollback push origin HEAD:gitops/staging
git worktree remove ../vehub-stg-rollback
kubectl -n argocd get applications
```

Revert không hạ schema Flyway. V12 chuyển URL sang key, vì vậy không quay về
backend chỉ đọc URL khi đã ghi key. Dùng bản sửa tương thích nếu cần.
Dừng port-forward và tunnel sau phiên rồi xoá kubeconfig tạm theo mục 5.

### 7.7 Ngân sách tài nguyên D3b

| Workload | CPU request / limit (m) | RAM request / limit (Mi) | PVC (Gi) |
|---|---:|---:|---:|
| backend | 500 / 2000 | 1024 / 2048 | – |
| mock-payment | 100 / 500 | 256 / 512 | – |
| web | 150 / 750 | 256 / 512 | – |
| checkin | 100 / 500 | 128 / 384 | – |
| postgres | 250 / 1250 | 512 / 1280 | 12 |
| redis | 100 / 500 | 128 / 512 | 2 |
| meilisearch | 100 / 750 | 256 / 1024 | 4 |
| minio | 100 / 750 | 256 / 1024 | 10 |
| mailpit | 25 / 200 | 64 / 192 | 1 |
| **Thường trực D3b** | **1425 / 7200** | **2880 / 7488** | **29** |
| migration tạm | 200 / 1000 | 256 / 768 | – |
| bucket-init tạm | 25 / 200 | 32 / 128 | – |

Tổng limit CPU vượt 6 vCPU, có thể bị throttling khi nhiều pod bận đồng thời.
Chưa gồm platform mục 6, k3s, hệ điều hành và pod tăng thêm khi rollout.
D3b không thêm tài nguyên AWS tính giờ.

## 8. D3c · Kiểm tra sau merge

1. Chủ VPS cập nhật bộ file platform, chạy lại 30-platform.sh như mục 7.3 với ACME_ENV=production. Kiểm tra argocd-cm có timeout.reconciliation 60s và jitter 0s. Nếu vẫn dùng chu kỳ cũ, kiểm tra rollout repo-server và application-controller sau nâng cấp Helm.
2. Kiểm tra ruleset cho phép GITHUB_TOKEN push fast-forward. Giữ chặn force push. Mục 7.2 dành cho bootstrap hoặc phục hồi. Bình thường CI tự đồng bộ.
3. Sau merge app, kiểm tra bốn digest trong Images, commit bot và tag trong origin/gitops/staging. Đối chiếu revision ba Application, header SHA đầy đủ và summary Staging smoke. Với merge chỉ đổi deploy, tag phải giữ nguyên. Health 200 chưa chứng minh chart mới đã sync, cần đối chiếu revision riêng.
4. Smoke đỏ thì xem tên bước trong summary và mục 7.6. Không tự rollback. Có thể chạy workflow_dispatch trên main với SHA đầy đủ, bỏ trống để chỉ đợi health 200 trước các phép thử đọc. F1 và kiểm tra XFF vẫn do người vận hành thực hiện.
5. D6 có hai proxy CloudFront → ALB. Cập nhật trusted proxies theo nguồn thực, kiểm tra cách mỗi hop chuẩn hoá XFF, chặn truy cập tắt và thử lại hai mạng cùng header giả trước khi mở prod.

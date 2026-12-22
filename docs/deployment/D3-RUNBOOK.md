# D3a · VPS staging

Chỉ chủ hạ tầng chạy các lệnh triển khai dưới đây. Dùng terminal riêng, không
ghi log phiên, chỉ lưu vps_ipv4 trong terraform.tfvars đã ignore. Không đưa giá trị thật vào Git.
Cần jq, AWS CLI, Terraform theo bootstrap, kubectl tương thích k3s trên máy cá nhân.
Xem [ADR-013](../adr/ADR-013-k3s-oidc.md). D3b mới gắn middleware vào ingress ứng dụng.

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

#!/usr/bin/env bash
set -euo pipefail
[[ $EUID == 0 ]]
cd "$(dirname "$0")"
issuer=${ISSUER_URL:?Terraform issuer_url}
[[ $issuer =~ ^https://vehub-stg-oidc-[a-z0-9-]+\.s3\.ap-southeast-1\.amazonaws\.com$ ]]
version=v1.37.4+k3s1
install -d -m 700 /etc/rancher/k3s
cat >/etc/rancher/k3s/config.yaml <<CFG
secrets-encryption: true
write-kubeconfig-mode: "600"
kubelet-arg:
  - fail-swap-on=false
kube-apiserver-arg:
  - service-account-issuer=$issuer
  - service-account-jwks-uri=$issuer/jwks
  - api-audiences=https://kubernetes.default.svc.cluster.local,sts.amazonaws.com,$issuer
CFG
tmp=$(mktemp)
trap 'unlink "$tmp"' EXIT
curl -fsSL "https://raw.githubusercontent.com/k3s-io/k3s/$version/install.sh" -o "$tmp"
manifests=/var/lib/rancher/k3s/server/manifests
install -d -m 700 "$manifests"
NS=kube-system envsubst <platform/limits.yaml >"$manifests/00-vehub-limits.yaml"
install -m 600 platform/traefik.yaml "$manifests/vehub-traefik.yaml"
INSTALL_K3S_SKIP_START=true INSTALL_K3S_VERSION=$version sh "$tmp"
systemctl enable k3s
systemctl restart k3s
timeout 180 bash -c 'until k3s kubectl get nodes -o name | grep -q node/; do sleep 3; done'
k3s kubectl wait node --all --for=condition=Ready --timeout=180s
k3s kubectl wait --for=create crd/middlewares.traefik.io --timeout=300s
k3s kubectl wait crd/middlewares.traefik.io --for=condition=Established --timeout=180s
k3s kubectl create namespace vehub-stg --dry-run=client -o yaml | k3s kubectl apply -f -
k3s kubectl apply -f platform/compress.yaml
k3s kubectl get --raw /.well-known/openid-configuration | jq -e --arg iss "$issuer" '.issuer==$iss and .jwks_uri==($iss+"/jwks")'
cat <<INFO
sudo k3s kubectl get --raw /openid/v1/jwks > jwks
sudo k3s kubectl get --raw /.well-known/openid-configuration > openid-configuration
{"issuer":"$issuer","jwks_uri":"$issuer/jwks","response_types_supported":["id_token"],"subject_types_supported":["public"],"id_token_signing_alg_values_supported":["RS256"]}
INFO

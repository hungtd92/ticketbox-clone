#!/usr/bin/env bash
set -euo pipefail
[[ $EUID == 0 ]]
cd "$(dirname "$0")/platform"
export KUBECONFIG=/etc/rancher/k3s/k3s.yaml
export ACME_ENV=${ACME_ENV:-staging}
[[ $ACME_ENV == staging || $ACME_ENV == production ]]
[[ ${ACME_EMAIL:?} =~ ^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+$ ]]
[[ ${ECR_ROLE_ARN:?} =~ ^arn:aws:iam::([0-9]{12}):role/vehub/vps-ecr-pull$ ]]
account=${BASH_REMATCH[1]}
[[ ${CERT_ROLE_ARN:?} == "arn:aws:iam::${account}:role/vehub/vps-cert-manager" ]]
export REGISTRY="${account}.dkr.ecr.ap-southeast-1.amazonaws.com"

version=v4.3.3
archive="helm-$version-linux-$(dpkg --print-architecture).tar.gz"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for file in "$archive" "$archive.sha256sum"; do
  curl -fsSL "https://get.helm.sh/$file" -o "$tmp/$file"
done
(cd "$tmp" && sha256sum -c "$archive.sha256sum" && tar xzf "$archive")
install -m 755 "$tmp/linux-$(dpkg --print-architecture)/helm" /usr/local/bin/helm

for ns in cert-manager argocd vehub-stg; do
  kubectl create namespace "$ns" --dry-run=client -o yaml | kubectl apply -f -
  NS="$ns" envsubst <limits.yaml | kubectl apply -f -
done
envsubst <cert.values.yaml |
  helm upgrade --install cert-manager cert-manager --repo https://charts.jetstack.io \
    --version v1.22.0 -n cert-manager --rollback-on-failure --wait -f -
envsubst <issuers.yaml | kubectl apply -f -
helm upgrade --install argocd argo-cd --repo https://argoproj.github.io/argo-helm \
  --version 10.20.12 -n argocd --rollback-on-failure --wait -f argo.values.yaml

k() { kubectl -n vehub-stg "$@"; }
if [[ -z $(k get secret ecr-pull --ignore-not-found -o name) ]]; then
  k create secret generic ecr-pull --type=kubernetes.io/dockerconfigjson \
    --from-literal=.dockerconfigjson='{"auths":{}}'
fi
envsubst <ecr.yaml | k apply -f -
job=$(k create job --from=cronjob/ecr-refresher "ecr-now-$(date +%s)" -o name)
k wait --for=condition=complete --timeout=300s "$job"

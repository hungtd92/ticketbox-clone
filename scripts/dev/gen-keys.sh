#!/usr/bin/env bash
set -euo pipefail
umask 077

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
keys_dir="$repo_root/.cache/auth"
mkdir -p "$keys_dir"

if [[ ! -s "$keys_dir/jwt-private.pem" ]]; then
  openssl genpkey -algorithm ED25519 -out "$keys_dir/jwt-private.pem"
fi
if [[ ! -s "$keys_dir/jwt-public.pem" ]]; then
  openssl pkey -in "$keys_dir/jwt-private.pem" -pubout -out "$keys_dir/jwt-public.pem"
fi
if [[ ! -s "$keys_dir/otp-hmac.key" ]]; then
  openssl rand -base64 32 > "$keys_dir/otp-hmac.key"
fi

if [[ ! -s "$keys_dir/mock-payment-hmac.key" ]]; then
  openssl rand -base64 32 > "$keys_dir/mock-payment-hmac.key"
fi

if [[ ! -e "$keys_dir/qr-private.pem" ]]; then
  openssl genpkey -algorithm ED25519 -out "$keys_dir/qr-private.pem"
fi
if [[ ! -e "$keys_dir/qr-private.pem.pub" ]]; then
  openssl pkey -in "$keys_dir/qr-private.pem" -pubout -out "$keys_dir/qr-private.pem.pub"
fi
chmod 600 "$keys_dir/qr-private.pem" "$keys_dir/qr-private.pem.pub"

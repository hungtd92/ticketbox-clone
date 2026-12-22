#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077
target=deploy/envs/staging/secrets/secrets.enc.yaml
if [[ -e "$target" ]]; then
  echo 'Refusing to overwrite existing staging credentials.' >&2
  exit 1
fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
trap 'exit 1' HUP INT TERM
for name in jwt qr; do
  openssl genpkey -algorithm ED25519 -out "$tmp/$name"
  openssl pkey -in "$tmp/$name" -pubout -out "$tmp/$name.pub"
done
python3 - "$tmp" >"$tmp/input.json" <<'PY'
import base64
import json
import secrets
import sys
from pathlib import Path

directory = Path(sys.argv[1])
values = {name: (directory / name).read_text() for name in ("jwt", "jwt.pub", "qr", "qr.pub")}
for key in ("POSTGRES_PASSWORD", "REDIS_PASSWORD", "MEILI_MASTER_KEY", "MOCK_PAYMENT_SECRET", "S3_SECRET_KEY"):
    values[key] = secrets.token_hex(32)
values["S3_ACCESS_KEY"] = secrets.token_hex(10)
values["OTP_HMAC_SECRET"] = base64.b64encode(secrets.token_bytes(32)).decode()
values["REDIS_URL"] = "redis://:" + values["REDIS_PASSWORD"] + "@redis:6379"
values["TURNSTILE_SECRET"] = "1x0000000000000000000000000000000AA"
json.dump({"apiVersion": "v1", "kind": "Secret", "metadata": {"name": "ticketbox"},
           "type": "Opaque", "data": {k: base64.b64encode(v.encode()).decode() for k, v in values.items()}}, sys.stdout)
PY
sops encrypt --filename-override "$target" --input-type json --output-type yaml "$tmp/input.json" >"$tmp/cipher"
grep -q '^sops:' "$tmp/cipher"
set -C
cat "$tmp/cipher" >"$target"

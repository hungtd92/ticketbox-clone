#!/usr/bin/env bash
set -euo pipefail
# Exercise the file operations in isolation, without writing to Git or using age keys.
# shellcheck source=scripts/dev/sync-staging.sh
source scripts/dev/sync-staging.sh
printf '%s\0' deploy/charts/test deploy/argocd/app.yaml "$tags" | check_scope
for outside in README.md deploy/envs/prod/values.yaml deploy/charts-old/example; do
  if printf '%s\0' "$tags" "$outside" | check_scope 2>/dev/null; then exit 1; fi
done
# HEAD necessarily shares history with itself, even in a shallow CI checkout.
if check_history HEAD HEAD 2>/dev/null; then exit 1; fi
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT
src="$fixture/src"
dst="$fixture/dst"
for path in "${paths[@]}"; do
  mkdir -p "$src/$path" "$dst/$path"
  echo new >"$src/$path/current"
  echo old >"$dst/$path/stale"
done
mkdir -p "$src/$(dirname "$secret")" "$dst/deploy/envs/prod"
touch "$dst/deploy/envs/prod/keep"
echo 'data: plaintext' >"$src/$secret"
if sync_files "$src" "$dst" sha-abcdef0 2>/dev/null; then exit 1; fi
cat >"$src/$secret" <<'SAMPLE'
data:
    test: ENC[AES256_GCM,fixture]
sops:
    age:
        - enc: |
            -----BEGIN AGE ENCRYPTED FILE-----
    mac: ENC[AES256_GCM,fixture]
SAMPLE
if sync_files "$src" "$dst" latest 2>/dev/null; then exit 1; fi
if sync_files "$src" "$dst" '' 2>/dev/null; then exit 1; fi
sync_files "$src" "$dst" sha-abcdef0
[[ $(grep -c 'sha-abcdef0$' "$dst/$tags") == 4 ]]
cp "$dst/$tags" "$fixture/saved"
echo unwanted >"$src/$tags"
sync_files "$src" "$dst" ''
cmp "$fixture/saved" "$dst/$tags"
cmp "$src/$secret" "$dst/$secret"
[[ -f "$dst/deploy/envs/prod/keep" ]]
for path in "${paths[@]}"; do
  [[ -f "$dst/$path/current" && ! -e "$dst/$path/stale" ]]
done
sync_files "$src" "$dst" sha-234abcd
[[ $(grep -c 'sha-234abcd$' "$dst/$tags") == 4 ]]

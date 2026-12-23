#!/usr/bin/env bash
set -euo pipefail
web=https://vehub-stg.lab.lukeiscoder.com
checkin=https://vehub-checkin-stg.lab.lukeiscoder.com
tmp=$(mktemp -d)
step=version
summary() {
  local rc=$?
  rm -rf "$tmp"
  echo "Staging smoke · $step · exit $rc" >> "$GITHUB_STEP_SUMMARY"
}
trap summary EXIT
[[ -z $EXPECTED || $EXPECTED =~ ^[a-f0-9]{40}$ ]]

get() {
  step=$1
  echo "Checking $step"
  status=$(curl -sS --max-time "${3:-15}" -D "$tmp/headers" -o "$tmp/body" -w '%{http_code}' "$2") || return 1
  [[ $status == 200 ]]
}

deadline=$((SECONDS + 600))
while true; do
  left=$((deadline - SECONDS))
  ((left > 0)) || exit 1
  if get health "$web/api/healthz" "$((left < 10 ? left : 10))"; then
    version=$(awk 'tolower($1)=="x-app-version:" {gsub(/\r/,"",$2); print $2}' "$tmp/headers")
    if [[ -z $EXPECTED || $version == "$EXPECTED" ]]; then break; fi
  fi
  left=$((deadline - SECONDS))
  ((left > 0)) || exit 1
  sleep "$((left < 10 ? left : 10))"
done

get home "$web/"
step=issuer
timeout 15 openssl s_client -connect "${web#https://}:443" -servername "${web#https://}" </dev/null 2>/dev/null |
  openssl x509 -noout -issuer -nameopt RFC2253 | grep -F "O=Let's Encrypt,"
get login "$checkin/login"
get jwks "$web/.well-known/jwks.json"
jq -e '(.keys | type=="array" and length>0) and all(.keys[];
  .kty=="OKP" and .crv=="Ed25519" and .alg=="EdDSA" and .use=="sig" and
  (.kid | type=="string" and length>0) and (.x | test("^[A-Za-z0-9_-]{43}$")) and (has("d") | not))' "$tmp/body" >/dev/null
step=headers
grep -Eiq '^x-content-type-options: *nosniff[[:space:]]*$' "$tmp/headers"
grep -Eiq '^x-frame-options: *(DENY|SAMEORIGIN)[[:space:]]*$' "$tmp/headers"
if get bucket "$web/event-covers/"; then exit 1; fi
[[ $status == 403 || $status == 404 ]]
get catalog "$web/api/v1/events?limit=48"
jq -e '.items | type=="array"' "$tmp/body" >/dev/null
if jq -e '.items | length>0' "$tmp/body" >/dev/null; then
  cover=$(jq -er '[.items[].coverUrl | select(type=="string")][0]' "$tmp/body")
  path=${cover#"$web"}
  [[ $path =~ ^/event-covers/[a-zA-Z0-9_-]+\.[a-zA-Z0-9]+$ ]]
  get cover "$web$path"
  grep -Eiq '^content-type: *image/' "$tmp/headers"
else
  echo 'Empty catalog, skipping image GET' >> "$GITHUB_STEP_SUMMARY"
fi
step=complete

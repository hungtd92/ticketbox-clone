#!/usr/bin/env bash
set -euo pipefail

app=$1
args=(--rm -d --name "vehub-$app" --network ticketbox_default --read-only --tmpfs /tmp:rw,mode=1777)
case "$app" in
  backend|mock-payment)
    bash scripts/dev/gen-keys.sh
    export MOCK_PAYMENT_SECRET="${MOCK_PAYMENT_SECRET:-$(cat .cache/auth/mock-payment-hmac.key)}"
    args+=(--env-file .env -e SPRING_PROFILES_ACTIVE=dev -e MOCK_PAYMENT_SECRET)
    if [[ $app == backend ]]; then
      port=8080
      export OTP_HMAC_SECRET="${OTP_HMAC_SECRET:-$(cat .cache/auth/otp-hmac.key)}"
      # Dev PEM files are mode 0600. Preserve their owner's access on bind mounts.
      [[ $(id -u) != 0 ]]
      args+=(--user "$(id -u):$(id -g)" -v "$PWD/.cache/auth:/keys:ro"
        -e OTP_HMAC_SECRET -e JWT_PRIVATE_KEY_PATH=/keys/jwt-private.pem
        -e JWT_PUBLIC_KEY_PATH=/keys/jwt-public.pem -e QR_SIGNING_KEY_PATH=/keys/qr-private.pem
        -e "DB_URL=jdbc:postgresql://postgres:5432/${POSTGRES_DB:-ticketbox}"
        -e REDIS_URL=redis://redis:6379 -e SMTP_HOST=mailpit -e MEILI_URL=http://meilisearch:7700
        -e S3_ENDPOINT=http://minio:9000)
    else
      port=8081
      args+=(-e MOCK_PAYMENT_WEBHOOK_URL=http://vehub-backend:8080/api/v1/payments/mock/webhook)
    fi
    target=$port ;;
  web|checkin)
    # Task loads .env. Only pass public settings to the UI.
    port=3000
    if [[ $app == checkin ]]; then port=3001; fi
    target=3000
    args+=(-e LOCAL_API_PROXY=true -e API_BASE_URL=http://vehub-backend:8080
      -e "WEB_TURNSTILE_MODE=${WEB_TURNSTILE_MODE:-fake}" -e WEB_TURNSTILE_SITE_KEY) ;;
  *) exit 2 ;;
esac
url="http://127.0.0.1:$port/healthz"
echo "$url"
docker run "${args[@]}" -p "127.0.0.1:$port:$target" "vehub/$app:dev"
sha=$(git rev-parse HEAD)
for attempt in {1..90}; do
  if headers=$(curl -s --max-time 3 -D - -o /dev/null "$url") &&
     grep -Eq '^HTTP/[^ ]+ 200 ' <<<"$headers" &&
     grep -Eiq "^X-App-Version: $sha[[:space:]]*$" <<<"$headers"; then
    echo "200 X-App-Version: $sha"
    if [[ $app == web || $app == checkin ]]; then
      page=/
      if [[ $app == checkin ]]; then page=/login; fi
      curl -fsS --max-time 30 -o /dev/null -w "Page $page HTTP %{http_code}\n" "http://127.0.0.1:$port$page"
      if docker container inspect vehub-backend >/dev/null 2>&1; then
        curl -fsS --max-time 10 -o /dev/null -w "API HTTP %{http_code}\n" "http://127.0.0.1:$port/api/healthz"
      fi
    fi
    exit 0
  fi
  sleep 1
done
echo "Health or revision mismatch for $app" >&2
exit 1

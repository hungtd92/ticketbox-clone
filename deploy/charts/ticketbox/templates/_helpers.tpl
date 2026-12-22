{{- define "app.image" -}}
{{- $tag := index .values.tags .name -}}
{{- if not (regexMatch "^sha-[0-9a-f]{7}$" $tag) }}{{ fail "Invalid application tag" }}{{ end -}}
{{ printf "%s/%s:%s" (required "registry is required" .values.registry) (index .values.apps .name).repository $tag }}
{{- end }}

{{- define "app.security" -}}
runAsNonRoot: true
runAsUser: 10001
runAsGroup: 10001
readOnlyRootFilesystem: true
allowPrivilegeEscalation: false
capabilities: {drop: [ALL]}
seccompProfile: {type: RuntimeDefault}
{{- end }}

{{- define "app.db" -}}
- {name: DB_URL, value: "jdbc:postgresql://postgres:5432/ticketbox"}
- {name: POSTGRES_USER, value: ticketbox}
- name: POSTGRES_PASSWORD
  valueFrom: {secretKeyRef: {name: ticketbox, key: POSTGRES_PASSWORD}}
{{- end }}

{{- define "app.env" -}}
{{- $v := .values -}}
{{- if eq .name "backend" }}
{{ include "app.db" . }}
- {name: SMTP_HOST, value: mailpit}
- {name: SMTP_PORT, value: "1025"}
- {name: MEILI_URL, value: "http://meilisearch:7700"}
- {name: S3_ENDPOINT, value: "http://minio:9000"}
- {name: S3_BUCKET, value: covers}
- {name: TICKETBOX_MANAGEMENT_ADDRESS, value: "0.0.0.0"}
- {name: TICKETBOX_RATELIMIT_TRUSTED_PROXIES, value: {{ $v.trustedProxies | quote }}}
- {name: TICKETBOX_TURNSTILE_MODE, value: cloudflare}
- {name: WEB_BASE_URL, value: "https://{{ $v.hosts.web }}"}
- {name: TICKETS_URL, value: "https://{{ $v.hosts.web }}/me/tickets"}
- {name: MOCK_PAYMENT_BASE_URL, value: "https://{{ $v.hosts.payment }}"}
- {name: JWT_PRIVATE_KEY_PATH, value: /keys/jwt}
- {name: JWT_PUBLIC_KEY_PATH, value: /keys/jwt.pub}
- {name: QR_SIGNING_KEY_PATH, value: /keys/qr}
{{- range list "REDIS_URL" "OTP_HMAC_SECRET" "S3_ACCESS_KEY" "S3_SECRET_KEY" "MEILI_MASTER_KEY" "TURNSTILE_SECRET" }}
- name: {{ . }}
  valueFrom: {secretKeyRef: {name: ticketbox, key: {{ . }}}}
{{- end }}
{{- else if eq .name "mock-payment" }}
- {name: SERVER_ADDRESS, value: "0.0.0.0"}
- {name: MOCK_PAYMENT_WEBHOOK_URL, value: "http://backend:8080/api/v1/payments/mock/webhook"}
{{- else }}
- {name: LOCAL_API_PROXY, value: "false"}
- {name: API_BASE_URL, value: "http://backend:8080"}
- {name: WEB_TURNSTILE_MODE, value: cloudflare}
- {name: WEB_TURNSTILE_SITE_KEY, value: {{ $v.siteKey | quote }}}
{{- end }}
{{- if or (eq .name "backend") (eq .name "web") }}
- {name: S3_PUBLIC_BASE_URL, value: "https://{{ $v.hosts.web }}"}
{{- end }}
{{- if or (eq .name "backend") (eq .name "mock-payment") }}
- name: MOCK_PAYMENT_SECRET
  valueFrom: {secretKeyRef: {name: ticketbox, key: MOCK_PAYMENT_SECRET}}
{{- end }}
{{- end }}

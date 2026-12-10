# BusyBox 1.37.0-musl supplies wget for the scratch-based Collector.
FROM busybox@sha256:f6a95d611e0a8780fabdb2aec43e31275b2720dfefa3e41b16835bfc42454478 AS probe
# OpenTelemetry Collector Contrib 0.123.0
FROM otel/opentelemetry-collector-contrib@sha256:e39311df1f3d941923c00da79ac7ba6269124a870ee87e3c3ad24d60f8aee4d2
COPY --from=probe /bin/busybox /busybox

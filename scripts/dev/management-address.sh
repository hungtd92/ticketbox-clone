#!/usr/bin/env bash
set -euo pipefail

address=${TICKETBOX_MANAGEMENT_ADDRESS:-127.0.0.1}
if [[ "${TICKETBOX_OTEL_ENABLED:-false}" == true && "$(uname -s)" == Linux ]]; then
    address=$(ip -4 -o addr show docker0 2>/dev/null | awk 'NR == 1 { split($4, ip, "/"); print ip[1] }') || address=
    if [[ -z "$address" ]]; then
        address=127.0.0.1
        echo "No docker0 address found. Prometheus cannot scrape backend management on Linux." >&2
    fi
fi
case "$address" in
    0.0.0.0|::|\*) echo "Management requires a specific bind address." >&2; exit 1 ;;
esac
printf '%s\n' "$address"

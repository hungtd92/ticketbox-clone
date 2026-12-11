#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

compose=(docker compose -f infra/docker-compose.yml)
obs=(docker compose -f infra/docker-compose.observability.yml)
results=test-results/load
queued=019b76da-a800-7000-8100-00000000000a
profile=${PROFILE:-smoke}
scenario=${SCENARIO:-spike}
chaos_mode=${CHAOS_MODE:-restart}

case "$profile" in
    smoke|full) divisor=1; capacity=5000 ;;
    laptop) divisor=4; capacity=1250 ;;
    *) echo "PROFILE must be smoke, laptop or full" >&2; exit 2 ;;
esac

db() {
    local name=$1
    shift
    "${compose[@]}" exec -T postgres psql -X -v ON_ERROR_STOP=1 -At -F '|'         -U "${POSTGRES_USER:-ticketbox}" -d "$name" "$@"
}

redis() {
    "${compose[@]}" exec -T redis redis-cli -n 1 --raw "$@"
}

dev_count() {
    db ticketbox -c "SELECT CASE WHEN to_regclass('app.users') IS NULL THEN 'SELECT ''absent''' ELSE 'SELECT count(*) FROM app.users' END" |
        db ticketbox
}

export_keys() {
    bash scripts/dev/gen-keys.sh
    export JWT_PRIVATE_KEY_PATH="${JWT_PRIVATE_KEY_PATH:-$PWD/.cache/auth/jwt-private.pem}"
    export JWT_PUBLIC_KEY_PATH="${JWT_PUBLIC_KEY_PATH:-$PWD/.cache/auth/jwt-public.pem}"
    export MOCK_PAYMENT_SECRET="${MOCK_PAYMENT_SECRET:-$(cat .cache/auth/mock-payment-hmac.key)}"
}

check_capacity() {
    local actual
    actual=$(db ticketbox_load -c "SELECT sum(total_qty) FROM inventory.ticket_types WHERE showtime_id = '$queued'")
    if [[ "$actual" != "$capacity" ]]; then
        echo "Expected $capacity queued tickets, found $actual. Stop load:up, run load:reset and prepare with PROFILE=$profile." >&2
        return 1
    fi
}

verify() {
    local rows before after name count attempt ok
    for attempt in {1..15}; do
        rows=$(db ticketbox_load < infra/k6/verify.sql) || return 1
        ok=1
        while IFS='|' read -r name count; do
            if [[ "$count" != 0 ]]; then ok=0; fi
        done <<< "$rows"
        if (( ok || attempt == 15 )); then break; fi
        sleep 2
    done
    while IFS='|' read -r name count; do
        if [[ "$count" == 0 ]]; then
            printf 'PASS %s (%s)\n' "$name" "$count"
        else
            printf 'FAIL %s (%s)\n' "$name" "$count"
        fi
    done <<< "$rows"
    before=$(cat "$results/dev-user-count.before") || return 1
    after=$(dev_count) || return 1
    if [[ "$before" == "$after" && -n "$before" ]]; then
        printf 'PASS dev user count (%s => %s)\n' "$before" "$after"
    else
        printf 'FAIL dev user count (%s => %s)\n' "$before" "$after"
        ok=0
    fi
    (( ok ))
}

latest_evidence() {
    find "$results" -maxdepth 1 -type f -name "$1" \
        -newer "$results/dev-user-count.before" | awk -F- '{ for (i = 1; i <= NF; i++) if ($i ~ /^[0-9]+T[0-9]+Z/) print $i, $0 }' |
        LC_ALL=C sort | tail -n 1 | cut -d ' ' -f 2-
}

verify_evidence() {
    local storm recovery ok=0
    storm=$(latest_evidence 'webhook-*-????????T??????Z.json') || return 1
    if [[ -z "$storm" ]]; then
        echo 'SKIP invalid-signature HTTP evidence (webhook storm not run for this database)'
    elif node - "$storm" <<'JS'
const { metrics } = JSON.parse(require('node:fs').readFileSync(process.argv[2], 'utf8'));
const rejected = metrics.invalid_webhook_rejected?.values;
const attempted = metrics.invalid_webhook_count?.values.count;
if (!attempted || rejected?.rate !== 1 || rejected.passes !== attempted) process.exit(1);
console.log(`PASS invalid webhook rejected (${rejected.passes}/${attempted})`);
JS
    then
        :
    else
        echo 'FAIL invalid webhook rejection evidence'
        ok=1
    fi

    recovery=$(latest_evidence 'chaos-*-recovery.txt') || return 1
    if [[ -z "$recovery" ]]; then
        echo 'SKIP Redis recovery evidence (chaos not run for this database)'
    elif ! grep '^PASS Redis inventory matches PostgreSQL after [0-9][0-9]* s$' "$recovery"; then
        echo 'FAIL Redis recovery evidence'
        ok=1
    fi
    return "$ok"
}

capture_observability() {
    local metrics='hikaricp_connections_active|hikaricp_connections_pending|hikaricp_connections_max|process_cpu_usage|system_cpu_usage|ticketbox_queue_admitted_total|ticketbox_ratelimit_failopen_total|k6_chaos_queue_outcomes_total|k6_chaos_hold_probes_total'
    local lookback=15m
    if [[ -n $(latest_evidence 'spike-*-errors.json') ]]; then
        # Retain a nearby comparison run, including built-in k6 status labels from runs
        # made before the Problem-code counter existed.
        lookback=30m
        metrics+='|k6_http_reqs_total|http_server_requests_seconds_count|ticketbox_problem_total'
    fi
    docker info --format '{{.NCPU}} CPUs / {{.MemTotal}} bytes RAM' > "$results/docker-resources.txt"
    curl --fail --silent --show-error --max-time 10 --get http://127.0.0.1:9090/api/v1/query \
        --data-urlencode "query={__name__=~\"$metrics\"}[$lookback]" > "$results/observability.json"
}

capture_run_diagnostics() {
    local start=$1 end=$2
    local metrics='http_server_requests_seconds_count|ticketbox_problem_total|hikaricp_connections_(active|pending|timeout_total)|process_cpu_usage|system_cpu_usage|container_cpu_usage_seconds_total|lettuce_command_.+|jvm_gc_pause_seconds_.+|ticketbox_task_duration_seconds_.+|ticketbox_ratelimit_failopen_total|ticketbox_queue_(admitted_total|waiting)'
    local interval="$((end - start + 5))s"
    local snapshot="$results/$LOAD_RUN_ID-prometheus"
    local prometheus=http://127.0.0.1:9090/api/v1
    curl --fail --silent --show-error --max-time 10 --get "$prometheus/query" \
        --data-urlencode "query={__name__=~\"$metrics\",job!=\"ticketbox-backend\"}[$interval]" \
        --data-urlencode "time=$end" > "$snapshot.json" || return 1
    curl --fail --silent --show-error --max-time 10 --get "$prometheus/query_range" \
        --data-urlencode 'query=histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket{job="ticketbox-loadtest"}[30s])))' \
        --data-urlencode "start=$start" --data-urlencode "end=$end" --data-urlencode 'step=5' \
        > "$snapshot-p95.json" || return 1
    curl --fail --silent --show-error --max-time 10 --get "$prometheus/query" \
        --data-urlencode "query={__name__=~\"k6_(http_reqs_total|spike_.+|chaos_.+)\",run_id=\"$LOAD_RUN_ID\"}[$interval]" \
        --data-urlencode "time=$end" > "$snapshot-k6.json" || return 1
    printf '%s\n' "Prometheus load window (Unix seconds): $start to $end"
}

save_spike_error_samples() {
    node - "$results/$LOAD_RUN_ID" <<'JS'
const fs = require('node:fs');
const base = process.argv[2];
const path = `${base}-error-samples.log`;
const log = fs.readFileSync(path, 'utf8');
const samples = Array.from(log.matchAll(/SPIKE_ERROR_SAMPLE ([^\s"]+)/g), ([, value]) =>
  JSON.parse(decodeURIComponent(value)),
).sort((a, b) => a.observedAt - b.observedAt);
const counts = new Map();
const firstErrors = samples.filter(({ status, code }) => {
  const key = `${status}:${code}`;
  const count = counts.get(key) || 0;
  counts.set(key, count + 1);
  return count < 20;
});
fs.writeFileSync(`${base}-errors.json`, JSON.stringify(firstErrors, null, 2) + '\n');
fs.unlinkSync(path);
JS
}

summarize_redis_commands() {
    local ip_buckets
    ip_buckets=
    if [[ "$scenario" == spike ]]; then
        ip_buckets=$(redis --scan --pattern 'ratelimit:v2:queue-status:ip:10.20.*' | awk 'END { print NR }') || return 1
    fi
    node - "$results/$LOAD_RUN_ID" "$1" "$2" "${SINGLE_IP:-false}" "$ip_buckets" <<'JS'
const fs = require('node:fs');
const [base, start, end, singleIp, ipBuckets] = process.argv.slice(2);
const path = `${base}.json`;
const summary = JSON.parse(fs.readFileSync(path, 'utf8'));
const snapshot = JSON.parse(fs.readFileSync(`${base}-prometheus.json`, 'utf8'));
const counters = snapshot.data.result.filter(({ metric }) =>
  metric.job === 'ticketbox-loadtest' && metric.__name__ === 'lettuce_command_completion_seconds_count');
const byCommand = {};
for (const { metric, values } of counters) {
  const first = values.findLast(([time]) => time <= Number(start));
  const last = values.at(-1);
  if (!last || last[0] <= Number(start)) continue;
  byCommand[metric.command] = (byCommand[metric.command] || 0) + Number(last[1]) - Number(first?.[1] || 0);
}
const requests = summary.metrics.http_reqs?.values.count;
const total = Object.values(byCommand).reduce((sum, count) => sum + count, 0);
summary.redisCommands = {
  windowStart: Number(start), windowEnd: Number(end), singleIp: singleIp === 'true',
  activeSyntheticStatusIpBuckets: ipBuckets === "" ? null : Number(ipBuckets),
  byCommand,
  perSecond: counters.length ? total / (Number(end) - Number(start)) : null,
  evalPerRequest: counters.length && requests ? (byCommand.EVAL || 0) / requests : null,
  evalshaPerRequest: counters.length && requests ? (byCommand.EVALSHA || 0) / requests : null,
};
fs.writeFileSync(path, JSON.stringify(summary, null, 2) + '\n');
JS
}

k6() {
    local extra_env=()
    if [[ -n "${K6_PROMETHEUS_RW_PUSH_INTERVAL:-}" ]]; then
        extra_env=(-e K6_PROMETHEUS_RW_PUSH_INTERVAL)
    fi
    GRAFANA_ADMIN_PASSWORD="${GRAFANA_ADMIN_PASSWORD:-unused-for-k6}" "${obs[@]}" run --rm --no-deps         --user "$(id -u):$(id -g)" -e PROFILE -e MOCK_PAYMENT_SECRET -e LOAD_RUN_ID         -e LOAD_SUMMARY -e CHAOS_START_EPOCH -e CHAOS_MODE -e SINGLE_IP ${extra_env[@]+"${extra_env[@]}"} k6 "$@"
}

wait_until() {
    local due=$1
    while (( $(date +%s) < due )); do sleep 1; done
}

inventory_snapshot() {
    db ticketbox_load -c "SELECT 'inventory:{' || showtime_id || '}:remaining:' || id,
            total_qty - sold_qty - held_qty FROM inventory.ticket_types ORDER BY id"
}

check_recovery() {
    local started=$1 snapshot after cached expected key count
    while (( $(date +%s) - started <= 120 )); do
        snapshot=$(inventory_snapshot) || return 1
        local keys=()
        expected=
        while IFS='|' read -r key count; do
            keys+=("$key")
            expected+="${expected:+$'\n'}$count"
        done <<< "$snapshot"
        if cached=$(redis MGET "${keys[@]}") && after=$(inventory_snapshot) &&
            [[ "$snapshot" == "$after" && "$expected" == "$cached" ]] &&
            (( $(date +%s) - started <= 120 )); then
            printf 'PASS Redis inventory matches PostgreSQL after %s s\n' "$(( $(date +%s) - started ))"
            return 0
        fi
        sleep 2
    done
    echo 'FAIL Redis inventory did not match PostgreSQL within 120 s'
    return 1
}

fail_open_count() {
    local address
    address=$(TICKETBOX_OTEL_ENABLED=true bash scripts/dev/management-address.sh) || return 1
    curl --fail --silent --show-error --max-time 5 "http://$address:8190/actuator/prometheus" |
        awk '$1 == "ticketbox_ratelimit_failopen_total" { print $2; found=1 } END { if (!found) exit 1 }'
}

chaos() (
    local pid stop_after=60 outage=30 stopped_at restarted_at fail_open_before fail_open_after
    if [[ "$chaos_mode" == restart ]]; then fail_open_before=$(fail_open_count) || return 1; fi
    if [[ "$profile" == smoke ]]; then stop_after=6; outage=8; fi
    # Allow time for container startup and setup before the shared test clock starts.
    export CHAOS_START_EPOCH=$(( $(date +%s) + 15 ))
    k6 run --tag "run_id=$LOAD_RUN_ID" --out experimental-prometheus-rw /scripts/chaos-redis.js &
    pid=$!
    wait_until "$(( CHAOS_START_EPOCH + stop_after ))"
    if ! kill -0 "$pid" 2>/dev/null; then wait "$pid"; return 1; fi
    if [[ "$chaos_mode" == flush ]]; then
        restarted_at=$(date +%s)
        local reply
        reply=$(redis FLUSHDB SYNC) && [[ "$reply" == OK ]] || { wait "$pid"; return 1; }
        printf 'flush\t%s\nplanned_flush\t%s\n' "$restarted_at" "$((CHAOS_START_EPOCH + stop_after))" \
            > "$results/$LOAD_RUN_ID-chaos-window.tsv"
        echo 'Flushed Redis DB 1'
    else
        if [[ -n "${diagnostic_dir:-}" ]]; then
            touch "$diagnostic_dir/redis-restarting" || return 1
        fi
        trap '"${compose[@]}" start redis >/dev/null' EXIT
        trap 'exit 130' INT
        trap 'exit 143' TERM
        printf 'stop_requested\t%s\n' "$(date +%s)" > "$results/$LOAD_RUN_ID-chaos-window.tsv"
        "${compose[@]}" stop redis || return 1
        stopped_at=$(date +%s)
        printf 'stopped\t%s\n' "$stopped_at" >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
        wait_until "$(( stopped_at + outage ))"
        restarted_at=$(date +%s)
        printf 'start_requested\t%s\n' "$restarted_at" >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
        "${compose[@]}" start redis || return 1
        local started_at
        started_at=$(date +%s)
        printf 'started\t%s\n' "$started_at" >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
        printf 'expected_503_ends\t%s\n' "$((started_at + 15))" >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
        trap - EXIT INT TERM
    fi
    local status=0
    if [[ "$chaos_mode" == restart && -n "${diagnostic_dir:-}" ]]; then
        if diagnostic_enable after-restart; then
            printf 'diagnostics_reenabled\t%s\n' "$(cat "$diagnostic_dir/config-after-restart-epoch.txt")" \
                >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
            rm -f "$diagnostic_dir/redis-restarting"
            diagnostic_info after-restart || status=1
        else
            status=1
        fi
    fi
    if check_recovery "$restarted_at" | tee "$results/$LOAD_RUN_ID-recovery.txt"; then
        printf 'inventory_recovered_observed\t%s\n' "$(date +%s)" >> "$results/$LOAD_RUN_ID-chaos-window.tsv"
    else
        status=1
    fi
    wait "$pid" || status=1
    if [[ "$chaos_mode" == flush ]]; then return "$status"; fi
    if fail_open_after=$(fail_open_count) && awk -v before="$fail_open_before" -v after="$fail_open_after" 'BEGIN { exit !(after > before) }'; then
        printf 'PASS Redis rate-limit fail-open counter (%s => %s)\n' "$fail_open_before" "$fail_open_after"
    else
        echo 'FAIL Redis rate-limit fail-open counter did not increase'
        status=1
    fi
    return "$status"
)

run() {
    if [[ -n "${REDIS_DIAGNOSTICS_RESTORE_RUN:-}" ]]; then
        source infra/k6/redis-diagnostics.sh
        diagnostic_recover
        return
    fi
    local script code=0 other
    case "$scenario" in
        spike|booking) script=$scenario ;;
        webhook) script=webhook-storm ;;
        chaos)
            script=chaos-redis
            case "$chaos_mode" in
                restart|flush) ;;
                *) echo 'MODE must be restart or flush' >&2; return 2 ;;
            esac
            export CHAOS_MODE="$chaos_mode"
            ;;
        *) echo 'SCENARIO must be spike, booking, webhook or chaos' >&2; return 2 ;;
    esac
    check_capacity
    export_keys
    export PROFILE="$profile"
    local run_name=$scenario
    if [[ "$scenario" == spike && "${SINGLE_IP:-false}" == true ]]; then run_name=spike-single-ip; fi
    if [[ "$scenario" == chaos && "$chaos_mode" == flush ]]; then run_name=chaos-flush; fi
    export LOAD_RUN_ID="$run_name-$profile-$(date -u +%Y%m%dT%H%M%SZ)"
    export LOAD_SUMMARY="/results/$LOAD_RUN_ID.json"
    for other in spike booking webhook-storm chaos-redis; do
        k6 inspect "/scripts/$other.js" >/dev/null
        printf 'PASS k6 inspect %s\n' "$other"
    done
    local start end
    local command=(k6 run --tag "run_id=$LOAD_RUN_ID" --out experimental-prometheus-rw)
    if [[ "$scenario" == chaos ]]; then
        command=(chaos)
    else
        if [[ "$scenario" == spike ]]; then
            command+=(--console-output "/results/$LOAD_RUN_ID-error-samples.log")
        fi
        command+=("/scripts/$script.js")
    fi
    if [[ "${REDIS_DIAGNOSTICS:-true}" == true ]]; then
        source infra/k6/redis-diagnostics.sh
        command=(diagnostic_run "${command[@]}")
    fi
    start=$(date +%s)
    "${command[@]}" || code=1
    end=$(date +%s)
    if [[ "$scenario" == spike && -f "$results/$LOAD_RUN_ID-error-samples.log" ]]; then
        save_spike_error_samples || code=1
    fi
    # Allow the backend's final counters to be scraped at 5 s resolution.
    wait_until "$((end + 5))"
    if capture_run_diagnostics "$start" "$((end + 5))"; then
        if [[ -f "$results/$LOAD_RUN_ID.json" ]]; then
            summarize_redis_commands "$start" "$((end + 5))" || code=1
        fi
    else
        echo 'Load diagnostics snapshot unavailable' >&2
        code=1
    fi
    verify | tee "$results/$LOAD_RUN_ID-verify.txt" || code=1
    printf 'Summary %s/%s.json\n' "$results" "$LOAD_RUN_ID"
    return "$code"
}

case "${1:-}" in
    reset)
        mkdir -p "$results"
        before=$(dev_count)
        printf '%s\n' "$before" > "$results/dev-user-count.before"
        # No FORCE: active connections are a cue to stop load:up before wiping the DB.
        db postgres -c 'DROP DATABASE IF EXISTS ticketbox_load'
        db postgres -c 'CREATE DATABASE ticketbox_load'
        redis FLUSHDB
        ;;
    prepare)
        export_keys
        export LOADTEST_INVENTORY_DIVISOR="$divisor"
        ./backend/gradlew --project-dir backend :app:prepareLoadDatabase :app:mintLoadTokens
        check_capacity
        printf '%s\n' "$divisor" > "$results/inventory-divisor"
        ;;
    verify)
        result=0
        verify || result=1
        verify_evidence || result=1
        capture_observability || echo 'Observability snapshot unavailable' >&2
        exit "$result"
        ;;
    run) run ;;
    *) echo 'Use a Taskfile load command' >&2; exit 2 ;;
esac

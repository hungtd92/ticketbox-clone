# Sourced by load.sh when collecting Redis evidence for a loadtest run.
diagnostic_config() {
    redis CONFIG GET latency-monitor-threshold slowlog-log-slower-than slowlog-max-len |
        paste - - | LC_ALL=C sort
}

diagnostic_no_dev() {
    local processes connections
    processes=$(ps -axo command=) || return 1
    connections=$(db ticketbox -c "SELECT count(*) FROM pg_stat_activity WHERE datname = 'ticketbox' AND pid <> pg_backend_pid() AND backend_type = 'client backend'") || return 1
    if grep -Eq '(^|/|[[:space:]])task[[:space:]]+dev([[:space:]]|$)|spring.profiles.active=dev([[:space:]]|$)' <<< "$processes" ||
        [[ "$connections" != 0 ]]; then
        echo 'Stop task dev and disconnect clients from ticketbox before Redis diagnostics.' >&2
        return 1
    fi
}

diagnostic_info() {
    local phase=$1 section
    for section in commandstats persistence stats cpu; do
        redis INFO "$section" > "$diagnostic_dir/$phase-info-$section.txt" || return 1
    done
}

diagnostic_snapshot() {
    local phase=$1 event
    # Keep only a classified first key and omit addresses, values, Lua and user identifiers.
    "${compose[@]}" exec -T redis redis-cli -n 1 --json SLOWLOG GET 1024 |
        node -e '
        const fs = require("node:fs");
        const rows = JSON.parse(fs.readFileSync(0, "utf8"));
        const safeKeys = [
          [/^queue:\{[^}]+\}:(config|waiting|tick|seq)$/, (_, type) => "queue:{[redacted]}:" + type],
          [/^queue:lookup:/, () => "queue:lookup:[redacted]"],
          [/^queue:\{[^}]+\}:(entry|user):/, (_, type) => "queue:{[redacted]}:" + type + ":[redacted]"],
          [/^ratelimit:v2:(queue-join|queue-status):(ip|user):/, (_, rule, scope) => "ratelimit:v2:" + rule + ":" + scope + ":[redacted]"],
          [/^inventory:/, () => "inventory:[redacted]"],
          [/^ticketbox:io-lease:/, () => "ticketbox:io-lease:[redacted]"],
          [/^queue:open$/, () => "queue:open"]
        ];
        const result = rows.map(([id, epoch, durationUs, args]) => {
          const command = args[0].toUpperCase();
          const script = /^(EVAL|EVALSHA)(_RO)?$/.test(command);
          const first = script ? (Number(args[2]) > 0 ? args[3] : "") : args[1];
          const match = first && safeKeys.find(([pattern]) => pattern.test(first));
          return { id, epoch, durationUs, command,
            ...(script && /^[a-f0-9]{40}$/.test(args[1]) ? { sha: args[1] } : {}),
            firstKey: match ? match[1](...first.match(match[0])) : first ? "[redacted]" : null };
        });
        process.stdout.write(JSON.stringify(result, null, 2) + "\n");
        ' > "$diagnostic_dir/$phase-slowlog.json" || return 1
    "${compose[@]}" exec -T redis redis-cli -n 1 --json LATENCY LATEST         > "$diagnostic_dir/$phase-latency-latest.json" || return 1
    node -e 'for (const [event] of JSON.parse(require("node:fs").readFileSync(process.argv[1]))) console.log(event)'         "$diagnostic_dir/$phase-latency-latest.json" > "$diagnostic_dir/$phase-latency-events.txt" || return 1
    while IFS= read -r event; do
        [[ "$event" =~ ^[a-z0-9-]+$ ]] || continue
        "${compose[@]}" exec -T redis redis-cli -n 1 --json LATENCY HISTORY "$event" </dev/null             > "$diagnostic_dir/$phase-latency-$event.json" || return 1
    done < "$diagnostic_dir/$phase-latency-events.txt"
    redis LATENCY DOCTOR > "$diagnostic_dir/$phase-latency-doctor.txt"
}

diagnostic_enable() {
    local phase=$1 attempt
    for attempt in {1..15}; do
        if [[ $(redis CONFIG SET latency-monitor-threshold 50 slowlog-log-slower-than 10000 slowlog-max-len 1024 </dev/null) == OK ]]; then
            diagnostic_config > "$diagnostic_dir/config-$phase.txt" || return 1
            if ! printf 'latency-monitor-threshold\t50\nslowlog-log-slower-than\t10000\nslowlog-max-len\t1024\n' |
                cmp -s - "$diagnostic_dir/config-$phase.txt"; then
                echo "Redis diagnostics settings did not match. See $diagnostic_dir." >&2
                return 1
            fi
            date +%s > "$diagnostic_dir/config-$phase-epoch.txt"
            return
        fi
        sleep 1
    done
    echo "Redis diagnostics settings could not be enabled. See $diagnostic_dir." >&2
    return 1
}

diagnostic_sample() {
    local redis_id=$1 start=$2 now next=$2 tick=0 snapshot_at=$2 cpu
    while [[ ! -e "$diagnostic_dir/stop-sampling" ]]; do
        now=$(date +%s)
        if [[ -e "$diagnostic_dir/redis-restarting" ]]; then
            printf '%s\t%s\n' "$now" 'restart' >> "$diagnostic_dir/redis-cpu.tsv"
        else
            cpu=$(docker stats --no-stream --format '{{.CPUPerc}}' "$redis_id") || cpu=
            printf '%s\t%s\n' "$now" "${cpu:-unavailable}" >> "$diagnostic_dir/redis-cpu.tsv"
            if (( now >= snapshot_at )) && [[ ! -e "$diagnostic_dir/redis-restarting" ]]; then
                snapshot_at=$((now + 16))
                if ! redis INFO persistence > "$diagnostic_dir/during-$now-info-persistence.txt" ||
                    ! diagnostic_snapshot "during-$now"; then
                    if [[ ! -e "$diagnostic_dir/redis-restarting" ]]; then
                        echo "Redis diagnostics sample incomplete at epoch $now." >&2
                        return 1
                    fi
                fi
            fi
        fi
        tick=$((tick + 1))
        next=$((start + tick * 2))
        # Skip elapsed ticks if Docker or Redis took longer than the sampling interval.
        while (( next <= $(date +%s) )); do
            tick=$((tick + 1))
            next=$((start + tick * 2))
        done
        wait_until "$next"
    done
}

diagnostic_restore_config() {
    local latency= slower= max_len= key value attempt
    while IFS=$'\t' read -r key value; do
        [[ "$value" =~ ^-?[0-9]+$ ]] || return 1
        case "$key" in
            latency-monitor-threshold) latency=$value ;;
            slowlog-log-slower-than) slower=$value ;;
            slowlog-max-len) max_len=$value ;;
            *) return 1 ;;
        esac
    done < "$diagnostic_dir/config-before.txt"
    [[ -n "$latency" && -n "$slower" && -n "$max_len" ]] || return 1
    for attempt in {1..15}; do
        if [[ $(redis CONFIG SET latency-monitor-threshold "$latency" slowlog-log-slower-than "$slower" slowlog-max-len "$max_len" </dev/null) == OK ]] &&
            diagnostic_config > "$diagnostic_dir/config-after.txt" &&
            cmp -s "$diagnostic_dir/config-before.txt" "$diagnostic_dir/config-after.txt"; then
            return 0
        fi
        sleep 1
    done
    echo "Redis CONFIG restoration failed. See $diagnostic_dir." >&2
    return 1
}

diagnostic_restore() {
    local status=$? failed=0
    trap - EXIT INT TERM
    if [[ -n "${diagnostic_sampler:-}" ]]; then
        touch "$diagnostic_dir/stop-sampling"
        wait "$diagnostic_sampler" || failed=1
    fi
    diagnostic_info after || failed=1
    diagnostic_snapshot after || failed=1
    diagnostic_restore_config || failed=1
    if (( failed )); then exit 1; fi
    exit "$status"
}

diagnostic_recover() {
    local run_id=${REDIS_DIAGNOSTICS_RESTORE_RUN:-}
    [[ "$run_id" =~ ^(spike(-single-ip)?|booking|webhook|chaos(-flush)?)-(smoke|laptop|full)-[0-9]{8}T[0-9]{6}Z$ ]] || return 2
    local diagnostic_dir="$results/$run_id-redis"
    [[ -s "$diagnostic_dir/config-before.txt" ]] || return 1
    diagnostic_restore_config
}

diagnostic_run() (
    local redis_id diagnostic_sampler= diagnostic_dir="$results/$LOAD_RUN_ID-redis"
    diagnostic_no_dev || return 1
    redis_id=$("${compose[@]}" ps -q redis) || return 1
    [[ -n "$redis_id" ]] || return 1
    mkdir "$diagnostic_dir" || return 1
    diagnostic_config > "$diagnostic_dir/config-before.txt" || return 1
    [[ $(wc -l < "$diagnostic_dir/config-before.txt") -eq 3 ]] || return 1
    trap diagnostic_restore EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    diagnostic_enable during || return 1
    diagnostic_info before || return 1
    diagnostic_snapshot before || return 1
    diagnostic_sample "$redis_id" "$(date +%s)" &
    diagnostic_sampler=$!
    export K6_PROMETHEUS_RW_PUSH_INTERVAL=1s
    "$@"
)

#!/usr/bin/env bash
set -euo pipefail

version=2.33.0
sha256=5f9d1f10056ed2b246fbb19543519b8066cda23d6aff19022dbdb84402d6c3ab
mkdir -p .cache/otel
jar=.cache/otel/opentelemetry-javaagent.jar

check_digest() {
    printf '%s  %s\n' "$sha256" "$1" | shasum -a 256 -c -
}

if [[ -f "$jar" ]] && check_digest "$jar"; then
    exit 0
fi

download=$(mktemp "$jar.XXXXXXXX")
trap 'rm -f "$download"' EXIT
curl --fail --silent --show-error --location --retry 3 --output "$download" \
    "https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v$version/opentelemetry-javaagent.jar"
check_digest "$download"
mv "$download" "$jar"

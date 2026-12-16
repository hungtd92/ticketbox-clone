#!/usr/bin/env bash
set -euo pipefail

version=2.14.0
case "$(uname -s)-$(uname -m)" in
  Darwin-arm64) platform=macos-arm64 ;;
  Darwin-x86_64) platform=macos-x86_64 ;;
  Linux-aarch64|Linux-arm64) platform=linux-arm64 ;;
  Linux-x86_64) platform=linux-x86_64 ;;
  *) echo "Install hadolint $version on PATH for this platform" >&2; exit 0 ;;
esac

mkdir -p .cache
dir=$(mktemp -d .cache/hadolint.XXXXXXXX)
asset=hadolint-$platform
url="https://github.com/hadolint/hadolint/releases/download/v$version/$asset"
curl -fsSL --retry 3 "$url.sha256" -o "$dir/checksum"
digest=$(awk 'NR==1 {print $1}' "$dir/checksum")
[[ $digest =~ ^[a-f0-9]{64}$ ]]
verify() { printf '%s  %s\n' "$digest" "$1" | shasum -a 256 -c -; }
if [[ ! -x .cache/hadolint ]] || ! verify .cache/hadolint; then
  curl -fsSL --retry 3 "$url" -o "$dir/$asset"
  verify "$dir/$asset"
  chmod 755 "$dir/$asset"
  mv "$dir/$asset" .cache/hadolint
fi
unlink "$dir/checksum"
rmdir "$dir"

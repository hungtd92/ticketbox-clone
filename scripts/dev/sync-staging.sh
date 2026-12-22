#!/usr/bin/env bash
set -euo pipefail

paths=(deploy/charts deploy/envs/staging deploy/argocd)
tags=deploy/envs/staging/image-tags.yaml
secret=deploy/envs/staging/secrets/secrets.enc.yaml
branch=gitops/staging

check_scope() {
  local file
  while IFS= read -r -d '' file; do
    case "$file" in
      deploy/charts/*|deploy/envs/staging/*|deploy/argocd/*) ;;
      *) echo 'Unexpected path outside staging deployment trees' >&2; return 1 ;;
    esac
  done
}

check_history() {
  local main_sha=$1 ref=$2 status
  if git merge-base "$main_sha" "$ref" >/dev/null; then
    echo "$ref shares history with main. Expected an orphan branch." >&2
    return 1
  else
    status=$?
    # Only exit 1 means that no merge base exists.
    [[ $status == 1 ]] || return "$status"
  fi
  git ls-tree -rz --name-only "$ref" | check_scope
}

# Only touch the three deployment trees. Both source and destination are temporary.
sync_files() {
  local src=$1 dst=$2 tag=$3 path app
  if [[ -n "$tag" && ! "$tag" =~ ^sha-[0-9a-f]{7}$ ]]; then
    echo 'Expected TAG=sha-<7 lowercase hex digits>' >&2
    return 1
  fi
  [[ -f "$src/$secret" ]] || { echo "Missing $secret on main" >&2; return 1; }
  if [[ -n $(find "$src" "$dst" -type l -print -quit) ]]; then
    echo 'Symlinks are not supported in staging deployment trees' >&2
    return 1
  fi
  python3 scripts/dev/check-staging-secrets.py "$src/deploy" || return 1
  for path in "${paths[@]}"; do
    mkdir -p "$dst/$path"
    if [[ $path == deploy/envs/staging ]]; then
      rsync -ac --delete --exclude=/image-tags.yaml "$src/$path/" "$dst/$path/"
    else
      rsync -ac --delete "$src/$path/" "$dst/$path/"
    fi
  done
  if [[ -n "$tag" ]]; then
    {
      echo tags:
      for app in backend mock-payment web checkin; do
        printf '  %s: %s\n' "$app" "$tag"
      done
    } >"$dst/$tags"
  fi
  [[ -s "$dst/$tags" ]] || { echo 'First sync requires TAG' >&2; return 1; }
  python3 scripts/dev/check-staging-secrets.py "$dst/deploy"
}

cleanup() {
  if [[ -f "$tree/.git" ]]; then
    git worktree remove --force "$tree" || return 1
  fi
  rm -rf "$tmp"
}

sync_staging() {
  local sha message tag=${STAGING_TAG:-} remote="refs/remotes/origin/$branch"
  sha=$(git rev-parse HEAD)
  if [[ $(git branch --show-current) != main ]] &&
     [[ "$sha" != "$(git rev-parse --verify refs/remotes/origin/main)" ]]; then
    echo 'Run from main or detached origin/main' >&2
    exit 1
  fi
  if [[ -n "$tag" && ! "$tag" =~ ^sha-[0-9a-f]{7}$ ]]; then
    echo 'Expected TAG=sha-<7 lowercase hex digits>' >&2
    exit 1
  fi
  git diff --quiet HEAD -- "${paths[@]}" || { echo 'Commit deployment changes on main first' >&2; exit 1; }
  tmp=$(mktemp -d)
  tree="$tmp/staging"
  trap cleanup EXIT
  mkdir "$tmp/src"
  git archive "$sha" -- "${paths[@]}" | tar -x -C "$tmp/src"
  [[ -f "$tmp/src/$secret" ]] || { echo "Missing $secret on main" >&2; exit 1; }
  python3 scripts/dev/check-staging-secrets.py "$tmp/src/deploy"
  if [[ $(git rev-parse --is-shallow-repository) != false ]]; then
    echo 'Fetch full history to verify orphan ancestry' >&2
    exit 1
  fi
  local ref
  for ref in "refs/heads/$branch" "$remote"; do
    if git show-ref --verify --quiet "$ref"; then
      check_history "$sha" "$ref"
    fi
  done
  # Fetch explicitly in the caller, including in CI. Never push from this script.
  if git show-ref --verify --quiet "refs/heads/$branch"; then
    git worktree add "$tree" "$branch"
    if git show-ref --verify --quiet "$remote"; then
      git -C "$tree" merge --ff-only "$remote"
    fi
  elif git show-ref --verify --quiet "$remote"; then
    git worktree add -b "$branch" "$tree" "$remote"
  else
    [[ -n "$tag" ]] || { echo 'First sync requires TAG' >&2; exit 1; }
    git worktree add --orphan -b "$branch" "$tree"
  fi
  sync_files "$tmp/src" "$tree" "$tag"
  git -C "$tree" add -A -- "${paths[@]}"
  git -C "$tree" ls-files -z | check_scope
  if ! git -C "$tree" diff --cached --quiet; then
    message="sync from main@$sha"
    if ! git -C "$tree" diff --cached --quiet -- "$tags"; then
      message="$message ($tag)"
    fi
    git -C "$tree" commit -m "$message"
  else
    echo 'Already in sync'
  fi
  echo "git push origin $branch"
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
  sync_staging
fi

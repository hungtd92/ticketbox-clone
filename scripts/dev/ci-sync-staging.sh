#!/usr/bin/env bash
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${GITHUB_REF:-} == refs/heads/main ]] || exit 1
git config user.name 'github-actions[bot]'
git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
branch=gitops/staging
for attempt in 1 2 3; do
  git fetch origin main "$branch"
  git merge --ff-only origin/main
  # Disposable runner only. Discard the unpublished commit after a lost push race.
  git branch -f "$branch" "origin/$branch"
  if [[ $PROMOTE == true ]]; then
    git merge-base --is-ancestor "$GITHUB_SHA" HEAD
    current=$(git show "origin/$branch:deploy/envs/staging/image-tags.yaml" | awk '/^  backend:/ {print $2}')
    if [[ $current =~ ^sha-([a-f0-9]{7})$ ]] && deployed=$(git rev-parse --verify "${BASH_REMATCH[1]}^{commit}") &&
       [[ $deployed != "$GITHUB_SHA" ]] && git merge-base --is-ancestor "$GITHUB_SHA" "$deployed"; then
      echo 'A newer image is already deployed' >&2
      exit 1
    fi
    task gitops:sync-staging TAG="sha-${GITHUB_SHA:0:7}"
  else
    task gitops:sync-staging
  fi
  if git push origin gitops/staging; then exit 0; fi
  base=$(git rev-parse "origin/$branch")
  git fetch origin "$branch"
  [[ $(git rev-parse "origin/$branch") != "$base" ]] || exit 1
  echo "Staging moved during attempt $attempt"
done
exit 1

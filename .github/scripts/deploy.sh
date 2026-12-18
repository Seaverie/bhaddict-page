#!/usr/bin/env bash
set -euo pipefail

target=$1
adapter=.github/scripts/deploy-target.sh
tag_pattern='^(v[0-9][A-Za-z0-9_.-]{0,126}|sha-[a-f0-9]{40})$'
[[ "$target" == staging || "$target" == production ]]
[[ "${IMAGE_TAG:-}" =~ $tag_pattern ]]

# Deployment server placeholder. Wire this adapter up after selecting a host.
if [[ ! -f "$adapter" ]]; then
  echo "::error::No deployment adapter configured. See docs/cicd.md."
  exit 1
fi

: "${BACKEND_HEALTH_URL:?Set BACKEND_HEALTH_URL in the GitHub environment}"
: "${STOREFRONT_SMOKE_URL:?Set STOREFRONT_SMOKE_URL in the GitHub environment}"
: "${ADMIN_SMOKE_URL:?Set ADMIN_SMOKE_URL in the GitHub environment}"

previous=$(bash "$adapter" current "$target")
if [[ -n "$previous" && ! "$previous" =~ $tag_pattern ]]; then
  echo "::error::The deployment adapter returned an invalid previous tag."
  exit 1
fi

page_up() {
  [[ $(curl --proto '=https' --silent --max-time 10 --output /dev/null --write-out '%{http_code}' "$1") == 200 ]]
}

smoke() {
  for attempt in {1..12}; do
    if curl --proto '=https' --fail --silent --max-time 10 "$BACKEND_HEALTH_URL" | jq -e '.status == "UP"' >/dev/null &&
       page_up "$STOREFRONT_SMOKE_URL" && page_up "$ADMIN_SMOKE_URL"; then
      return 0
    fi
    sleep 5
  done
  return 1
}

if bash "$adapter" apply "$target" "$IMAGE_TAG" && smoke; then
  echo "Deployment passed smoke checks."
  exit 0
fi

if [[ -z "$previous" ]]; then
  echo "::error::Deployment failed and no previous release exists. Restore the initial server state."
elif bash "$adapter" apply "$target" "$previous" && smoke; then
  echo "::error::Deployment failed. The previous image tag was restored and verified."
else
  echo "::error::Deployment failed and rollback could not be verified. Check the server."
fi
exit 1

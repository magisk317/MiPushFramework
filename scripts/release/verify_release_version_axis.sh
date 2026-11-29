#!/usr/bin/env bash
# Verifies a release's client-visible version axis before anything is published.
#
# The in-app release source (ui-kit AppUpdateChecker) judges a release by the
# versionCode recorded in its build-info.json asset, while beta CI devices run
# allocator-issued builds. Two failure directions both end the same way on
# devices: the release is silently judged "up to date".
#   - below the newest beta CI manifest watermark (the code a beta device can
#     already be running), or
#   - at or below the previous release's recorded code (a downgrade).
# This gate fails the publish job at release time instead of leaving the
# channel deaf.
#
# Usage:
#   verify_release_version_axis.sh <versionCode>
#   verify_release_version_axis.sh --selftest
set -euo pipefail

API_BASE="${CI_API_V4_URL:-https://gitlab.com/api/v4}"
PROJECT_REF="${CI_PROJECT_ID:-magisk3171%2FMiPushFramework}"
PROJECT_API="$API_BASE/projects/$PROJECT_REF"
CI_BUILD_JOB="android:build"
CI_BRANCH="beta"
CI_DIST_DIR="ci-dist/io.github.magisk317.mipush"
MANIFEST_NAME="mipush-ci-manifest.json"
BUILD_INFO_ASSET="build-info.json"
SCAN_PAGES=4
PAGE_SIZE=25
SIDECAR_SHAPE='^[A-Za-z0-9._+-]+-[0-9]{8}_[0-9]{6}$'

api_get() {
  curl --silent --show-error --location --max-time 20 "$1"
}

# Pure decision over the recorded axes; prints a verdict line starting with
# OK / WARN / FAIL. --selftest pins this contract.
axis_verdict() {
  local release="$1" beta_found="$2" beta="$3" prev_found="$4" prev="$5"
  local beta_label="n/a" prev_label="n/a"
  if [[ "$beta_found" == "yes" ]]; then
    beta_label="$beta"
    if (( release < beta )); then
      printf 'FAIL: release versionCode %s is below the beta CI watermark %s; every beta CI device would judge this release up to date\n' "$release" "$beta"
      return 0
    fi
    if (( release == beta )); then
      printf 'WARN: release versionCode %s equals the beta CI watermark %s\n' "$release" "$beta"
      return 0
    fi
  fi
  if [[ "$prev_found" == "yes" ]]; then
    prev_label="$prev"
    if (( release <= prev )); then
      printf 'FAIL: release versionCode %s is not above the previous release %s\n' "$release" "$prev"
      return 0
    fi
  fi
  printf 'OK: release versionCode %s clears the recorded axes (beta watermark: %s, previous release: %s)\n' \
    "$release" "$beta_label" "$prev_label"
}

# Newest successful beta pipeline that actually staged the CI build job; its
# manifest carries the versionCode the newest beta build baked. Scheduled
# housekeeping pipelines succeed without staging build artifacts, so the list
# is walked back the same way the client probe does.
beta_ci_watermark() {
  local page pipeline_json job_id jobs_json sidecar manifest_code
  local -a pipeline_ids=()
  for page in $(seq 1 "$SCAN_PAGES"); do
    pipeline_json="$(api_get "$PROJECT_API/pipelines?ref=$CI_BRANCH&status=success&per_page=$PAGE_SIZE&page=$page")" || return 1
    [[ -n "$pipeline_json" ]] || return 1
    mapfile -t pipeline_ids < <(printf '%s' "$pipeline_json" | python3 -c '
import json, sys
data = json.load(sys.stdin)
if not isinstance(data, list):
    raise SystemExit(1)
for entry in data:
    print(entry["id"])
' 2>/dev/null) || return 1
    [[ "${#pipeline_ids[@]}" -gt 0 ]] || return 1
    for pipeline_id in "${pipeline_ids[@]}"; do
      jobs_json="$(api_get "$PROJECT_API/pipelines/$pipeline_id/jobs?per_page=100")" || continue
      job_id="$(printf '%s' "$jobs_json" | CI_BUILD_JOB="$CI_BUILD_JOB" python3 -c '
import json, os, sys
data = json.load(sys.stdin)
if not isinstance(data, list):
    raise SystemExit(1)
name = os.environ["CI_BUILD_JOB"]
match = next(
    (job["id"] for job in data if job.get("name") == name and job.get("artifacts_file")),
    None,
)
print(match if match is not None else "")
' 2>/dev/null)" || continue
      [[ -n "$job_id" ]] || continue
      sidecar="$(api_get "$PROJECT_API/jobs/$job_id/artifacts/$CI_DIST_DIR/version.txt" 2>/dev/null | tr -d '[:space:]')"
      printf '%s' "$sidecar" | grep -qE "$SIDECAR_SHAPE" || continue
      manifest_code="$(api_get "$PROJECT_API/jobs/$job_id/artifacts/$CI_DIST_DIR/$sidecar/$MANIFEST_NAME" 2>/dev/null | python3 -c '
import json, sys
print(json.load(sys.stdin).get("versionCode", 0))
' 2>/dev/null)" || continue
      [[ "$manifest_code" =~ ^[0-9]+$ ]] || continue
      printf '%s\n' "$manifest_code"
      return 0
    done
  done
  return 1
}

# The previous release's recorded code (permalink/latest resolves to it because
# this gate runs before the new Release object exists). Releases generated
# before build-info.json carried a versionCode print nothing: comparison skipped.
previous_release_code() {
  local release_json asset_url
  release_json="$(api_get "$PROJECT_API/releases/permalink/latest")" || return 1
  asset_url="$(printf '%s' "$release_json" | BUILD_INFO_ASSET="$BUILD_INFO_ASSET" python3 -c '
import json, os, sys
data = json.load(sys.stdin)
for link in data.get("assets", {}).get("links", []):
    if link.get("name") == os.environ["BUILD_INFO_ASSET"]:
        print(link.get("direct_asset_url") or link.get("url") or "")
        break
' 2>/dev/null)" || return 1
  [[ -n "$asset_url" ]] || return 1
  api_get "$asset_url" 2>/dev/null | python3 -c '
import json, sys
print(json.load(sys.stdin).get("versionCode", ""))
' 2>/dev/null
}

selftest() {
  local verdict fail=0
  expect() {
    local expected="$1" release="$2" beta_found="$3" beta="$4" prev_found="$5" prev="$6"
    verdict="$(axis_verdict "$release" "$beta_found" "$beta" "$prev_found" "$prev")"
    if [[ "$verdict" != "$expected"* ]]; then
      printf 'FAIL: expected %s, got: %s\n' "$expected" "$verdict" >&2
      fail=1
    fi
  }
  # release above the beta watermark and the previous release
  expect OK 1768 yes 1767 yes 1757
  # below the beta watermark: the 2026-11-29 incident shape (iid 1129 vs device 1763)
  expect FAIL 1129 yes 1763 yes 1757
  # equal to the beta watermark: warn, not a downgrade
  expect WARN 1767 yes 1767 no 0
  # no beta watermark reachable: previous-release comparison still enforced
  expect OK 1768 no 0 yes 1767
  expect FAIL 1767 no 0 yes 1768
  # neither reachable: nothing to compare against
  expect OK 1768 no 0 no 0
  # pre-build-info previous release: skipped
  expect OK 1000 no 0 no 0
  if (( fail == 0 )); then
    echo "OK: axis verdict fixtures passed"
  fi
  return "$fail"
}

usage() {
  cat >&2 <<'EOF'
Usage:
  verify_release_version_axis.sh <versionCode>   verify a release against the beta CI watermark and the previous release
  verify_release_version_axis.sh --selftest      run the verdict fixtures offline
EOF
}

main() {
  local release_code="${1:-}"
  if [[ -z "$release_code" ]]; then
    echo "ERROR: release versionCode is required" >&2
    usage
    return 2
  fi
  if [[ ! "$release_code" =~ ^[0-9]+$ ]]; then
    echo "ERROR: release versionCode must be numeric: $release_code" >&2
    return 2
  fi

  local beta_found="no" beta="0" prev_found="no" prev="0" verdict
  if beta="$(beta_ci_watermark)"; then
    beta_found="yes"
  else
    echo "WARN: no beta CI manifest watermark reachable; skipping the beta axis comparison" >&2
    beta="0"
  fi
  if prev="$(previous_release_code)" && [[ -n "$prev" && "$prev" =~ ^[0-9]+$ ]]; then
    prev_found="yes"
  else
    echo "WARN: previous release carries no build-info versionCode; skipping the monotonicity comparison" >&2
    prev="0"
  fi

  verdict="$(axis_verdict "$release_code" "$beta_found" "$beta" "$prev_found" "$prev")"
  printf '%s\n' "$verdict"
  [[ "$verdict" != "FAIL"* ]]
}

case "${1:-}" in
  --selftest)
    selftest
    ;;
  -h | --help | "")
    usage
    [[ -n "${1:-}" ]] && exit 0 || exit 2
    ;;
  *)
    main "$1"
    ;;
esac

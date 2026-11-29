#!/usr/bin/env bash
# Guard-time assertion (runs before the APK job resolves any versionCode): the
# release publish flow must still verify the client-visible version axis, and
# the verification script must pass its own verdict fixtures. Removing either
# half would silently reintroduce the 2026-11-29 axis drift, where the update
# checker judged releases by the tag pipeline iid while devices ran
# allocator-scale builds and every release read as "up to date".
set -euo pipefail

root_dir="$1"
publish="$root_dir/scripts/release/publish_mipush_release.sh"
verify="$root_dir/scripts/release/verify_release_version_axis.sh"

if [[ ! -f "$verify" ]]; then
  echo "FAIL: release axis verification script is missing: $verify" >&2
  exit 1
fi
bash "$verify" --selftest

if ! grep -q "verify_release_version_axis.sh" "$publish"; then
  echo "FAIL: publish_mipush_release.sh no longer calls verify_release_version_axis.sh" >&2
  exit 1
fi
echo "PASS: release version-axis gate is wired into the publish flow and self-verified"

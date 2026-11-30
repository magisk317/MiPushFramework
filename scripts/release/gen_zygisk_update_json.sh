#!/usr/bin/env bash
# Publish-side generator for the MiPushZygisk update manifest.
#
# The Zygisk module ships inside THIS repo's release: the zips are built from the
# pinned MiPushZygisk source and attached next to the APKs. The module's update
# channel is therefore owned here as well - every tag publishes
#   mipush/mipush-zygisk-update.json  (+ mipush-zygisk-changelog.md)
# as a release asset, and the module.prop baked into the zip advertises the
# permanent permalink below. KernelSU and Magisk read that URL on the module
# screen and offer the update with no app involved:
#   they parse {version, versionCode, zipUrl, changelog} and only act when the
#   remote versionCode is greater than the installed one.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="${MIPUSH_FRAMEWORK_ROOT:-$(cd "$SCRIPT_DIR/../.." && pwd)}"

PERMALINK="https://gitlab.com/magisk3171/MiPushFramework/-/releases/permalink/latest/downloads/mipush/mipush-zygisk-update.json"
MANIFEST_NAME="mipush-zygisk-update.json"
CHANGELOG_NAME="mipush-zygisk-changelog.md"

usage() {
  cat >&2 <<'EOF'
Usage: gen_zygisk_update_json.sh --tag vX.Y.Z --asset-dir DIR [options]

  --tag TAG           Release tag the assets will be published under.
  --asset-dir DIR     Prepared release asset directory (zips already copied in).
  --notes FILE        Release notes copied out as the module changelog.
  --base-url URL      Release web base (default: $CI_PROJECT_URL).
  --carry-forward     When no Zygisk zip is present (build skipped), re-publish
                      the currently advertised manifest so the permalink that
                      installed modules poll keeps resolving.
EOF
}

TAG=""
ASSET_DIR=""
NOTES=""
BASE_URL="${CI_PROJECT_URL:-https://gitlab.com/magisk3171/MiPushFramework}"
CARRY_FORWARD="false"

while (( $# )); do
  case "$1" in
    --tag) TAG="${2:-}"; shift 2 ;;
    --asset-dir) ASSET_DIR="${2:-}"; shift 2 ;;
    --notes) NOTES="${2:-}"; shift 2 ;;
    --base-url) BASE_URL="${2:-}"; shift 2 ;;
    --carry-forward) CARRY_FORWARD="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "ERROR: unknown argument: $1" >&2; usage; exit 2 ;;
  esac
done

[[ -n "$TAG" ]] || { echo "ERROR: --tag is required" >&2; exit 2; }
[[ -d "$ASSET_DIR" ]] || { echo "ERROR: --asset-dir is not a directory: $ASSET_DIR" >&2; exit 2; }

universal_zip="$(find "$ASSET_DIR" -maxdepth 1 -type f -name 'universal_MiPushZygisk_v*_release.zip' | sort | head -n1)"

if [[ -z "$universal_zip" ]]; then
  if [[ "$CARRY_FORWARD" != "true" ]]; then
    echo "Zygisk channel: no universal zip in $ASSET_DIR; manifest not refreshed for $TAG."
    exit 0
  fi
  # A release without Zygisk assets (pinned source unavailable) must not 404 the
  # permalink that every installed module polls, so re-publish the manifest the
  # previous release is still advertising. A missing one on the very first run is
  # not an error: the channel simply stays dark until a Zygisk-enabled tag.
  if curl --fail --silent --show-error --location --max-time 60 \
      --output "$ASSET_DIR/$MANIFEST_NAME" \
      "https://gitlab.com/magisk3171/MiPushFramework/-/releases/permalink/latest/downloads/mipush/$MANIFEST_NAME"; then
    echo "Zygisk channel: carried the previous $MANIFEST_NAME forward for $TAG."
  else
    rm -f "$ASSET_DIR/$MANIFEST_NAME"
    echo "WARNING: no Zygisk zip and no previous manifest; the update channel stays dark for $TAG." >&2
  fi
  exit 0
fi

if [[ -n "$NOTES" ]]; then
  [[ -f "$NOTES" ]] || { echo "ERROR: notes file not found: $NOTES" >&2; exit 1; }
  cp "$NOTES" "$ASSET_DIR/$CHANGELOG_NAME"
else
  printf '### %s\n\nSee the release page for details.\n' "$TAG" > "$ASSET_DIR/$CHANGELOG_NAME"
fi

python3 - "$universal_zip" "$TAG" "$ASSET_DIR" "$BASE_URL" "$PERMALINK" "$MANIFEST_NAME" "$CHANGELOG_NAME" <<'PY'
import json
import sys
import zipfile
from pathlib import Path

zip_path, tag_name, asset_dir, base_url, permalink, manifest_name, changelog_name = sys.argv[1:8]
asset_dir = Path(asset_dir)
zip_path = Path(zip_path)

with zipfile.ZipFile(zip_path) as archive:
    try:
        prop_text = archive.read("module.prop").decode("utf-8")
    except KeyError:
        raise SystemExit(f"ERROR: {zip_path.name} has no module.prop")

prop = {}
for line in prop_text.splitlines():
    line = line.strip()
    if not line or line.startswith("#") or "=" not in line:
        continue
    key, value = line.split("=", 1)
    prop[key] = value

version = prop.get("version", "")
version_code = prop.get("versionCode", "")
update_json_url = prop.get("updateJson", "")

if not version or not version_code:
    raise SystemExit(f"ERROR: {zip_path.name} module.prop lacks version/versionCode")
if not version_code.isdigit():
    raise SystemExit(f"ERROR: versionCode is not an integer: {version_code}")
if version != tag_name:
    raise SystemExit(
        f"ERROR: packaged module version {version} does not match release tag {tag_name};"
        " bump the Zygisk pin / version axis before tagging"
    )
if update_json_url != permalink:
    raise SystemExit(
        "ERROR: packaged module.prop advertises\n"
        f"  {update_json_url or '(nothing)'}\n"
        "but the release publishes\n"
        f"  {permalink}\n"
        "the pinned MiPushZygisk source predates the update channel; bump MIPUSH_ZYGISK_REF"
    )

base = f"{base_url.rstrip('/')}/-/releases/{tag_name}/downloads/mipush"
manifest = {
    "version": version,
    "versionCode": int(version_code),
    "zipUrl": f"{base}/{zip_path.name}",
    "changelog": f"{base}/{changelog_name}",
}
(asset_dir / manifest_name).write_text(json.dumps(manifest, indent=2) + "\n")
print(f"Zygisk channel: {manifest_name} -> {version} ({version_code})")
PY

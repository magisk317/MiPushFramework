#!/usr/bin/env bash
# Static regression checks for GitLab CI behavior that shell tests cannot see.
# Pins blocking artifact staging and the optional Zygisk leg. The combined
# optional Detekt job retired to the GitHub mirror (.github/workflows/
# detekt.yml) in January 2027; its pin did not die with the job, it moved
# below and is enforced from the mirror workflow instead.
set -euo pipefail
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root_dir="$(cd "$script_dir/../../.." && pwd)"
ci_file="$root_dir/.gitlab-ci.yml"
[[ -f "$ci_file" ]] || { echo "missing $ci_file" >&2; exit 1; }

python3 - "$ci_file" <<'PY'
from pathlib import Path
import re
import sys

path = Path(sys.argv[1])
lines = path.read_text(encoding="utf-8").splitlines()
top_level_key = re.compile(r"^[A-Za-z0-9_.:/-]+:\s*(?:#.*)?$")
direct_field = re.compile(r"^  ([A-Za-z0-9_.-]+):(?:\s.*)?$")


def fail(message):
    raise SystemExit(f"FAIL: {message}")


def get_job(name):
    header = f"{name}:"
    starts = [i for i, line in enumerate(lines) if line == header]
    if len(starts) != 1:
        fail(f"expected one top-level {header!r} job, found {len(starts)}")
    start = starts[0]
    end = len(lines)
    for i in range(start + 1, len(lines)):
        if top_level_key.fullmatch(lines[i]):
            end = i
            break
    return lines[start + 1:end]


def get_field(job, name):
    header = f"  {name}:"
    starts = [i for i, line in enumerate(job)
              if line.startswith(header) and (line == header or line[len(header)].isspace())]
    if len(starts) != 1:
        fail(f"expected one {name!r} field, found {len(starts)}")
    start = starts[0]
    end = len(job)
    for i in range(start + 1, len(job)):
        if direct_field.match(job[i]):
            end = i
            break
    return job[start + 1:end]


build = get_job("android:build")
zygisk_arm = get_job("zygisk:build:arm")
if not any(re.fullmatch(r"  allow_failure:\s*true\s*(?:#.*)?", line)
           for line in zygisk_arm):
    fail("beta zygisk:build:arm must be optional so Android artifacts can ship independently")
script = get_field(build, "script")
# after_script is optional since the OTEL restatement was ripped out (2026-12-31):
# without a job-level override the job inherits .magisk_android_base verbatim.
after_header = "  after_script:"
_after_starts = [i for i, line in enumerate(build)
                 if line.startswith(after_header) and (line == after_header or line[len(after_header)].isspace())]
after_script = build[_after_starts[0] + 1:] if _after_starts else []

reference = next((i for i, line in enumerate(script)
                 if line.strip() == "- !reference [.magisk_android_build, script]"), None)
verify = next((i for i, line in enumerate(script)
               if line.strip() == 'bash scripts/checks/verify_release_artifact.sh "$apk" || status=1'), None)
stage = next((i for i, line in enumerate(script)
              if line.strip() == "- bash scripts/ci/stage_ci_dist.sh"), None)
if reference is None:
    fail("android:build script no longer runs the inherited .magisk_android_build script")
if verify is None:
    fail("android:build script is missing its release-artifact verification")
if stage is None:
    fail("stage_ci_dist.sh must run as a blocking android:build script command")
if not reference < verify < stage:
    fail("staging must follow both the inherited build and artifact verification")
if any("stage_ci_dist.sh" in line and not line.lstrip().startswith("#")
       for line in after_script):
    fail("stage_ci_dist.sh must not run from after_script")

# The combined optional Detekt job retired to the GitHub mirror. The same
# invariants must survive there: a non-blocking Detekt step (in GitHub,
# continue-on-error answers GitLab's allow_failure) still running the
# combined detekt + qualityGateDetekt task list.
detekt_workflow = path.parent / ".github" / "workflows" / "detekt.yml"
if not detekt_workflow.is_file():
    fail("the Detekt mirror workflow .github/workflows/detekt.yml is missing")
detekt_lines = detekt_workflow.read_text(encoding="utf-8").splitlines()
run_index = next((i for i, line in enumerate(detekt_lines)
                  if line.strip() == "- name: Run Detekt"), None)
if run_index is None:
    fail("the Detekt mirror workflow no longer has a 'Run Detekt' step")
step_end = next((i for i in range(run_index + 1, len(detekt_lines))
                 if re.match(r"\s*- name:", detekt_lines[i])), len(detekt_lines))
step = detekt_lines[run_index + 1:step_end]
if not any(re.fullmatch(r"\s*continue-on-error:\s*true\s*(?:#.*)?", line)
           for line in step):
    fail("the Detekt mirror step must stay non-blocking (continue-on-error: true), "
         "the way android:detekt kept allow_failure: true")
arguments = next((line for line in step if re.match(r"\s*arguments:", line)), None)
if arguments is None:
    fail("the Detekt mirror 'Run Detekt' step lost its Gradle arguments line")
for task in ("detekt", "qualityGateDetekt"):
    if not re.search(rf"(?:\s){task}(?:\s|$)", f" {arguments.strip()}"):
        fail(f"the Detekt mirror arguments must keep the combined task {task}")

print("OK: Android staging is blocking; beta Zygisk is optional; "
      "the Detekt contracts survive in the GitHub mirror workflow")
PY

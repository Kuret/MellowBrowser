#!/usr/bin/env bash
# Device tests use isolated Gradle-managed AVDs. Opt in to public network tests
# with NETWORK=true. Never pass account credentials to this runner.
set -euo pipefail

cd "$(dirname "$0")/.."
for suite in app:Debug tablet:Debug smoke:Smoke; do
    module="${suite%:*}"
    variant="${suite#*:}"
    device=phone
    selection=()
    if [[ $module == tablet ]]; then
        device=tablet
        module=app
        selection=(-Pandroid.testInstrumentationRunnerArguments.class=app.mellowbrowser.android.WideLayoutTest)
    elif [[ $module == app ]]; then
        selection=(-Pandroid.testInstrumentationRunnerArguments.notClass=app.mellowbrowser.android.WideLayoutTest)
    fi
    if [[ "${NETWORK:-false}" != true ]]; then
        selection+=(-Pandroid.testInstrumentationRunnerArguments.notAnnotation=androidx.test.filters.LargeTest)
    fi
    ./gradlew ":$module:${device}${variant}AndroidTest" --rerun "${selection[@]}" \
        -Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect \
        "-Pandroid.testInstrumentationRunnerArguments.network=${NETWORK:-false}"
    # A runner crash can otherwise look like a successful run of zero tests.
    result="$module/build/outputs/androidTest-results/managedDevice/${variant,,}/$device/TEST-$device.xml"
    python3 - "$result" <<'PY'
import os
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

tests = list(ET.parse(sys.argv[1]).iter("testcase"))
run = [case for case in tests if not any(case.find(tag) is not None for tag in ("skipped", "failure", "error"))]
print(f"{len(run)} of {len(tests)} tests ran")
if not run or len(run) != len(tests):
    sys.exit(1)
metrics = []
for logfile in Path(sys.argv[1]).parent.glob("logcat-*.txt"):
    for label, value in re.findall(r"MellowMetrics:\s+(launchMs|firstPagePaintMs|tabSwitchMs)=(\d+)",
                                   logfile.read_text(errors="replace")):
        metrics.append(f"- {label} = {value} ms")
if metrics:
    print("\n".join(metrics))
    if os.getenv("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
            print("\n".join(metrics), file=summary)
PY
done

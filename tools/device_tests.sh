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
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

tests = list(ET.parse(sys.argv[1]).iter("testcase"))
run = [case for case in tests if not any(case.find(tag) is not None for tag in ("skipped", "failure", "error"))]
print(f"{len(run)} of {len(tests)} tests ran")
if not run or len(run) != len(tests):
    sys.exit(1)
result = Path(sys.argv[1])
if "smoke" in result.parts:
    path = result.with_name("logcat-app.mellowbrowser.smoke.ReleaseTest-navigationPrivacy.txt")
    log = path.read_text(errors="replace")
    if "TestRunner: started: navigationPrivacy" not in log:
        sys.exit("Navigation privacy test did not start")
    if any(value in log for value in ("mellowNavigationMarker", "mellowConsoleMarker")):
        sys.exit("The optimized browser logged the test URL or page console message")
PY
done
python3 tools/performance.py --device --report app/build/reports/device-performance.json
